package com.jonathancruzate.metamuseandroidauto;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/** Muse for Android Auto's own accessibility service — the two things only
 *  an accessibility service can do for a normal app, and the whole
 *  reason v2 needs no MacroDroid:
 *
 *  1. Volume-key long-presses (key-event filtering). Active ONLY
 *     while a session is armed (SessionState.armed), so everyday
 *     volume behavior is untouched:
 *       hold Volume DOWN          -> mute
 *       hold Volume UP            -> unmute
 *       hold BOTH volume buttons  -> hang up
 *     A short press still changes the volume (re-applied manually,
 *     since the press is consumed while armed).
 *
 *  2. endCall(): find Muse's in-call end control in the active
 *     window and click it — view-id candidates from the REA pass
 *     (end_voice_button) plus text/description candidates; fallback
 *     Back, then Home (the same chain as the retired macro).
 *
 *  3. startVoice() (v2.1): the URI deep link into Muse voice
 *     (hatch://voice) is TrustedCaller-gated to Meta-signed apps,
 *     so no outside app can fire it. Instead talk() opens Muse
 *     via ACTION_ASSIST and this service taps Muse's own voice
 *     button when the Muse window appears (SessionState
 *     .awaitingVoiceTap), which starts the same session the deep
 *     link would have.
 *
 *  4. The stateless toggle hunt (v2.5.8): toggleTalk() arms
 *     SessionState.awaitingToggle and opens Muse; on the first
 *     readable Muse window this service decides from what is
 *     live — session UI present (isVoiceSessionLive) -> endCall(),
 *     absent -> the voice-button tap. No stored state is read or
 *     written for the decision (Jonathan's order 2026-12-11).
 *     The same observation maintains SessionState.armed, the
 *     in-memory volume-key gate: session UI seen -> armed, Muse
 *     window with a voice button and no session UI -> disarmed.
 */
public class DriveAccessibilityService extends AccessibilityService {

    public static volatile DriveAccessibilityService instance;

    private static final long LONG_PRESS_MS = 550;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean upHeld = false;
    private boolean downHeld = false;
    private boolean gestureFired = false;
    private Runnable pendingGesture;

    @Override
    protected void onServiceConnected() {
        instance = this;
        CrashLog.install(this);
        // v2.7.0: warm the optional Shizuku UserService binding
        // off-thread so a boosted tap fallback inside a hunt does
        // not pay bind latency. No-op without the boost.
        ShizukuBoost.prewarm(this);
        // v2.5.8: nothing to restore — there is no persisted
        // session flag anymore. SessionState.armed starts false
        // and is re-derived from the next Muse window observation.
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // v2.3.1 guarded: this service runs constantly, so an
        // uncaught throw here is a background crash loop — the
        // exact "crashing frequently" pattern Device Care reports.
        try {
            if (event == null || event.getPackageName() == null
                    || !"com.facebook.aura".contentEquals(event.getPackageName())) {
                return;
            }
            // Window content is read on demand in endCall(); events
            // wake the hunts while a Talk or a Toggle is pending.
            if (SessionState.awaitingVoiceTap) scheduleVoiceHunt();
            if (SessionState.awaitingToggle) scheduleToggleHunt();
            // v2.5.8: keep the volume-key gate (SessionState.armed)
            // observation-derived — a Muse window showing the
            // session UI arms it; a Muse window showing the voice
            // button with no session UI disarms it (e.g. a session
            // ended on Muse's own screen). Cheap node checks on
            // Muse events only; never writes anything to disk.
            reconcileArmedFromWindow();
        } catch (Throwable t) { CrashLog.record(this, "onAccessibilityEvent", t); }
    }

    // ---- start voice (v2.1: tap Muse's own voice button) ----

    private int voiceHuntAttempts = 0;
    private boolean voiceHuntRunning = false;
    private final Runnable voiceHuntStep = new Runnable() {
        @Override
        public void run() {
            if (!SessionState.awaitingVoiceTap) {
                voiceHuntRunning = false;
                return;
            }
            if (tryTapVoiceButton()) {
                SessionState.awaitingVoiceTap = false;
                voiceHuntRunning = false;
                SessionState.setArmed(true);
                SessionControl.buzz(DriveAccessibilityService.this, 80);
                return;
            }
            voiceHuntAttempts++;
            if (voiceHuntAttempts >= 8) { // ~7s of retries, then stop hunting
                SessionState.awaitingVoiceTap = false;
                voiceHuntRunning = false;
                return;
            }
            handler.postDelayed(this, 900);
        }
    };

    private void scheduleVoiceHunt() {
        if (voiceHuntRunning) return;
        voiceHuntRunning = true;
        voiceHuntAttempts = 0;
        handler.postDelayed(voiceHuntStep, 400);
    }

    // ---- live-session detection (v2.5.8) ----

    private static final String[] SESSION_IDS = {
            "com.facebook.aura:id/hatch-voice-end-call-button",
            "com.facebook.aura:id/hatch-voice-call-connected",
            "com.facebook.aura:id/hatch-floating-call-controls",
            "com.facebook.aura:id/end_voice_button",
            "com.facebook.aura:id/end_call_button",
            "com.facebook.aura:id/voice_end_call",
    };
    private static final String[] SESSION_LABELS = {
            "End voice call", "Mute voice call", "End call", "Hang up", "Leave call",
    };
    private static final String[] VOICE_IDS = {
            "com.facebook.aura:id/hatch_voice_button",
            "com.facebook.aura:id/voice_button",
            "com.facebook.aura:id/voice_call_button",
            "com.facebook.aura:id/start_voice_button",
    };

    private AccessibilityNodeInfo museRoot() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null || root.getPackageName() == null
                    || !"com.facebook.aura".contentEquals(root.getPackageName())) {
                return null;
            }
            return root;
        } catch (Throwable t) {
            return null;
        }
    }

    private boolean hasAnyId(AccessibilityNodeInfo root, String[] ids) {
        for (String id : ids) {
            try {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
                if (nodes != null && !nodes.isEmpty()) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    /** True when the Muse window shows a live voice session.
     *  Detection only — this never clicks. (searchByDescription
     *  below clicks as a side effect when it matches, so label
     *  detection uses findAccessibilityNodeInfosByText plus a
     *  non-clicking description walk — see hasDescription.) */
    private boolean isVoiceSessionLive(AccessibilityNodeInfo root) {
        if (hasAnyId(root, SESSION_IDS)) return true;
        for (String label : SESSION_LABELS) {
            try {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(label);
                if (nodes != null) {
                    for (AccessibilityNodeInfo n : nodes) {
                        CharSequence t = n.getText();
                        CharSequence d = n.getContentDescription();
                        if ((t != null && label.equalsIgnoreCase(t.toString()))
                                || (d != null && label.equalsIgnoreCase(d.toString()))) {
                            return true;
                        }
                    }
                }
                if (hasDescription(root, label)) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private boolean hasDescription(AccessibilityNodeInfo node, String label) {
        try {
            if (node == null) return false;
            CharSequence desc = node.getContentDescription();
            if (desc != null && label.equalsIgnoreCase(desc.toString())) return true;
            for (int i = 0; i < node.getChildCount(); i++) {
                if (hasDescription(node.getChild(i), label)) return true;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean hasVoiceButton(AccessibilityNodeInfo root) {
        if (hasAnyId(root, VOICE_IDS)) return true;
        String[] labels = {"Voice call", "Start voice call", "Voice mode", "Voice", "Talk"};
        for (String label : labels) {
            try {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(label);
                if (nodes != null && !nodes.isEmpty()) return true;
                if (hasDescription(root, label)) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    /** Maintain SessionState.armed from live observation (v2.5.8). */
    private void reconcileArmedFromWindow() {
        try {
            AccessibilityNodeInfo root = museRoot();
            if (root == null) return;
            if (isVoiceSessionLive(root)) {
                SessionState.setArmed(true);
            } else if (hasVoiceButton(root)) {
                SessionState.setArmed(false);
            }
        } catch (Throwable t) { CrashLog.record(this, "reconcileArmedFromWindow", t); }
    }

    // ---- the stateless toggle hunt (v2.5.8) ----

    /** Kick from SessionControl.toggleTalkNow(): covers Muse
     *  already being foreground, where the re-launch may emit no
     *  fresh window event. Single-flight with the event path. */
    public void beginToggleHunt() {
        if (SessionState.awaitingToggle) scheduleToggleHunt();
    }

    private int toggleHuntAttempts = 0;
    private boolean toggleHuntRunning = false;
    private final Runnable toggleHuntStep = new Runnable() {
        @Override
        public void run() {
            try {
                if (!SessionState.awaitingToggle) {
                    toggleHuntRunning = false;
                    return;
                }
                AccessibilityNodeInfo root = museRoot();
                if (root != null) {
                    if (!SessionState.toggleDecided) {
                        SessionState.toggleEnding = isVoiceSessionLive(root);
                        SessionState.toggleDecided = true;
                    }
                    if (SessionState.toggleEnding) {
                        // End: endCall() taps the end control or
                        // falls back Back -> Home on its own.
                        SessionState.clearToggleHunt();
                        toggleHuntRunning = false;
                        SessionState.setArmed(false);
                        SessionControl.end(DriveAccessibilityService.this);
                        return;
                    }
                    if (tryTapVoiceButton()) {
                        SessionState.clearToggleHunt();
                        toggleHuntRunning = false;
                        SessionState.setArmed(true);
                        SessionControl.buzz(DriveAccessibilityService.this, 80);
                        DriveMediaService svc = DriveMediaService.active;
                        if (svc != null) svc.reflectPlaying();
                        return;
                    }
                }
                toggleHuntAttempts++;
                if (toggleHuntAttempts >= 8) { // ~7s of retries, then stop
                    // Nothing tapped and nothing stored: the next
                    // press decides fresh from the live screen.
                    SessionState.clearToggleHunt();
                    toggleHuntRunning = false;
                    return;
                }
                handler.postDelayed(this, 900);
            } catch (Throwable t) {
                CrashLog.record(DriveAccessibilityService.this, "toggleHuntStep", t);
                SessionState.clearToggleHunt();
                toggleHuntRunning = false;
            }
        }
    };

    private void scheduleToggleHunt() {
        if (toggleHuntRunning) return;
        toggleHuntRunning = true;
        toggleHuntAttempts = 0;
        handler.postDelayed(toggleHuntStep, 400);
    }

    private boolean tryTapVoiceButton() {
        try { return tryTapVoiceButtonInner(); }
        catch (Throwable t) { CrashLog.record(this, "tryTapVoiceButton", t); return false; }
    }

    private boolean tryTapVoiceButtonInner() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null
                || !"com.facebook.aura".contentEquals(root.getPackageName())) {
            return false;
        }
        // 1) view-id candidates (resource names from the REA DEX pass)
        String[] ids = {
                "com.facebook.aura:id/hatch_voice_button",
                "com.facebook.aura:id/voice_button",
                "com.facebook.aura:id/voice_call_button",
                "com.facebook.aura:id/start_voice_button",
        };
        for (String id : ids) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
            if (nodes != null && !nodes.isEmpty() && clickNode(nodes.get(0))) return true;
        }
        // 2) exact text / description candidates
        String[] labels = {"Voice call", "Start voice call", "Voice mode", "Voice", "Talk"};
        for (String label : labels) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(label);
            if (nodes != null) {
                for (AccessibilityNodeInfo n : nodes) {
                    CharSequence t = n.getText();
                    CharSequence d = n.getContentDescription();
                    if ((t != null && label.equalsIgnoreCase(t.toString()))
                            || (d != null && label.equalsIgnoreCase(d.toString()))) {
                        if (clickNode(n)) return true;
                    }
                }
            }
            if (searchByDescription(root, label)) return true;
        }
        return false;
    }

    @Override
    public void onInterrupt() {}

    // ---- volume keys ----

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        try { return onKeyEventInner(event); }
        catch (Throwable t) { CrashLog.record(this, "onKeyEvent", t); return false; }
    }

    private boolean onKeyEventInner(KeyEvent event) {
        if (event == null) return false;
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return false;
        }
        if (!SessionState.armed) {
            return false; // not our session: leave volume keys alone
        }
        boolean isUp = code == KeyEvent.KEYCODE_VOLUME_UP;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() > 0) return true; // consume repeats
            if (isUp) upHeld = true; else downHeld = true;
            scheduleGesture();
            return true; // consume while armed; short presses re-applied on release
        }
        if (event.getAction() == KeyEvent.ACTION_UP) {
            boolean wasHeld = isUp ? upHeld : downHeld;
            if (isUp) upHeld = false; else downHeld = false;
            if (!gestureFired && wasHeld) {
                // short press: give the volume change back
                android.media.AudioManager am =
                        (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    am.adjustStreamVolume(android.media.AudioManager.STREAM_VOICE_CALL,
                            isUp ? android.media.AudioManager.ADJUST_RAISE
                                 : android.media.AudioManager.ADJUST_LOWER, 0);
                }
            }
            if (!upHeld && !downHeld) {
                cancelGesture();
                gestureFired = false;
            }
            return true;
        }
        return true;
    }

    private void scheduleGesture() {
        cancelGesture();
        pendingGesture = new Runnable() {
            @Override
            public void run() {
                gestureFired = true;
                if (upHeld && downHeld) {
                    SessionControl.end(DriveAccessibilityService.this);
                } else if (downHeld) {
                    SessionControl.mute(DriveAccessibilityService.this);
                } else if (upHeld) {
                    SessionControl.unmute(DriveAccessibilityService.this);
                }
            }
        };
        handler.postDelayed(pendingGesture, LONG_PRESS_MS);
    }

    private void cancelGesture() {
        if (pendingGesture != null) {
            handler.removeCallbacks(pendingGesture);
            pendingGesture = null;
        }
    }

    // ---- hang up ----

    public void endCall() {
        try { endCallInner(); }
        catch (Throwable t) { CrashLog.record(this, "endCall", t); }
    }

    private void endCallInner() {
        // Any active window: the floating call controls can sit
        // over another app, and the view ids below are
        // Muse-specific, so searching a foreign root is safe.
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            // 1) view-id candidates. v2.6.2: the live session
            // markers (hatch-voice-end-call-button first) were
            // missing here, so Hang up never tapped the actual
            // end control even though session detection saw it;
            // only stale REA-era ids were tried, then the
            // Back/Home fallback left the floating session up.
            String[] ids = {
                    "com.facebook.aura:id/hatch-voice-end-call-button",
                    "com.facebook.aura:id/end_voice_button",
                    "com.facebook.aura:id/end_call_button",
                    "com.facebook.aura:id/voice_end_call",
            };
            for (String id : ids) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
                if (nodes != null && !nodes.isEmpty() && clickNode(nodes.get(0))) return;
            }
            // 2) exact text / content-description candidates.
            // Exact match only: findAccessibilityNodeInfosByText
            // is a substring search, and clicking its first hit
            // could land on "Mute voice call" or a container.
            String[] labels = {"End voice call", "End call", "Hang up", "Leave call"};
            for (String label : labels) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(label);
                if (nodes != null) {
                    for (AccessibilityNodeInfo n : nodes) {
                        CharSequence t = n.getText();
                        CharSequence d = n.getContentDescription();
                        if ((t != null && label.equalsIgnoreCase(t.toString()))
                                || (d != null && label.equalsIgnoreCase(d.toString()))) {
                            if (clickNode(n)) return;
                        }
                    }
                }
                if (searchByDescription(root, label)) return;
            }
        }
        // 3) fallback chain (was the END macro's chain). v2.7.0:
        // prefer shell key injection when the optional Shizuku
        // boost is on, fall back to the accessibility global
        // actions on any boost failure. Same chain either way.
        if (ShizukuBoost.key(this, "back") != null) {
            performGlobalAction(GLOBAL_ACTION_BACK);
        }
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (ShizukuBoost.key(DriveAccessibilityService.this,
                        "home") != null) {
                    performGlobalAction(GLOBAL_ACTION_HOME);
                }
            }
        }, 600);
    }

    /** v2.6.2: tap Muse's own in-call mute/unmute control.
     *  System mic mute alone did not reliably starve the
     *  session, which is why car Mute/Pause read as dead.
     *  Exact-label only, and only the control matching the
     *  wanted direction is tapped, so this never toggles the
     *  wrong way. Returns true when a tap landed. */
    public boolean tapMuteControl(boolean wantMuted) {
        try {
            AccessibilityNodeInfo root = museRoot();
            if (root == null) return false;
            String[] labels = wantMuted
                    ? new String[]{"Mute voice call", "Mute"}
                    : new String[]{"Unmute voice call", "Unmute"};
            for (String label : labels) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(label);
                if (nodes != null) {
                    for (AccessibilityNodeInfo n : nodes) {
                        CharSequence tx = n.getText();
                        CharSequence d = n.getContentDescription();
                        if ((tx != null && label.equalsIgnoreCase(tx.toString()))
                                || (d != null && label.equalsIgnoreCase(d.toString()))) {
                            if (clickNode(n)) return true;
                        }
                    }
                }
                if (searchByDescription(root, label)) return true;
            }
            return false;
        } catch (Throwable t) {
            CrashLog.record(this, "tapMuteControl", t);
            return false;
        }
    }

    private boolean searchByDescription(AccessibilityNodeInfo node, String label) {
        // Stale nodes (window changed mid-walk) throw on access;
        // treat that as "not found", never as a crash.
        try {
            if (node == null) return false;
            CharSequence desc = node.getContentDescription();
            if (desc != null && label.equalsIgnoreCase(desc.toString()) && clickNode(node)) {
                return true;
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                if (searchByDescription(node.getChild(i), label)) return true;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean clickNode(AccessibilityNodeInfo node) {
        try {
            AccessibilityNodeInfo n = node;
            while (n != null) {
                if (n.isClickable()
                        && n.performAction(
                                AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true;
                }
                n = n.getParent();
            }
            // v2.7.0 optional Shizuku boost: no clickable ancestor
            // accepted the click (or none exists, the React Native
            // touchable case). When the boost is on, inject a real
            // tap at the node's on-screen center instead. When it
            // is off, or injection fails, this returns false and
            // the hunt retries exactly as before v2.7.0.
            android.graphics.Rect bounds = new android.graphics.Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.width() > 0 && bounds.height() > 0
                    && ShizukuBoost.tapPx(this, bounds.centerX(),
                            bounds.centerY()) == null) {
                return true;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }
}
