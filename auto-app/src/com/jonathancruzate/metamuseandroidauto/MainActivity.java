package com.jonathancruzate.metamuseandroidauto;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Phone-side face of Muse for Android Auto v2: explains the setup, shows
 *  live status, and doubles as an off-car test panel — every button
 *  fires exactly what the car surface / volume keys fire. No
 *  MacroDroid anywhere: control is in-app since v2. */
public class MainActivity extends Activity {

    private static final int REQ_PICK_AVATAR = 4711;

    // Material 3 window size class width breakpoints (dp).
    private static final int BP_MEDIUM_DP = 600;
    private static final int BP_EXPANDED_DP = 840;
    private static final int BP_LARGE_DP = 1200;

    // Wide-screen layout caps and button bounds (dp).
    private static final int CONTENT_MAX_WIDTH_DP = 720;
    private static final int BUTTON_MIN_WIDTH_DP = 180;
    private static final int BUTTON_MAX_WIDTH_DP = 360;

    private TextView status;
    private TextView crashView;
    private TextView boostStatus;
    private Button boostRequestBtn;
    private Button boostEnableBtn;
    private ScrollView scroll;
    private LinearLayout contentRoot;
    private final List<Button> actionButtons = new ArrayList<Button>();
    private int lastAppliedWidthPx = -1;
    private int lastAppliedBucket = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLog.install(this);
        // v2.5.8: no persisted mic-toggle state to load — the
        // toggle is stateless (SessionState doc).

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.canvas));
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        contentRoot = root;

        root.addView(buildHeader("Muse for Android Auto"));

        TextView body = new TextView(this);
        body.setText("\nIn the car: open Android Auto, pick Muse for Android Auto as the media source, "
                + "open Muse Voice Mode. The car shows four controls:\n"
                + "- Microphone button (Talk to Muse) = the voice toggle: press once to start "
                + "Muse Voice Mode (opens Muse and starts a voice session); press it again "
                + "to hang up and end the session.\n"
                + "- Play / Pause = your microphone only, once a session is running: "
                + "Play = mic live, Pause = mic muted. It does not start or end the session.\n"
                + "- Mute / Unmute button = the same mute as Pause, in one tap; "
                + "the label flips with your mic state.\n"
                + "- Stop / Hang up = end the voice session.\n\n"
                + "Eyes-free on the phone, once a session is armed (Talk or Play):\n"
                + "hold Volume DOWN = mute - hold Volume UP = unmute - "
                + "hold BOTH volume buttons = hang up.\n\n"
                + "One-time setup:\n"
                + "1. Enable the Muse for Android Auto accessibility service (hang-up tap + volume keys). With the optional Shizuku boost granted below, one tap does this step for you.\n"
                + "2. Android Auto > Developer settings > Unknown sources ON.\n"
                + "3. Screen off is OK: Talk wakes the phone first. If your lock screen is secure "
                + "(fingerprint / PIN), Android shows its unlock prompt and the session starts "
                + "right after you unlock. No app can skip a secure lock; for fully hands-free "
                + "starts, set Extend Unlock (Smart Lock) to keep the phone unlocked on your "
                + "car's Bluetooth.\n");
        styleText(body, 14, R.color.foreground, false);
        root.addView(body);

        root.addView(hairline());
        root.addView(section("Setup"));
        root.addView(button("Enable accessibility service", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        }));

        // v2.7.0 optional Shizuku boost (suite pattern: Device
        // Assistance v1.57.0). Quiet when Shizuku is absent: one
        // status line, no prompt, no nag, and every feature above
        // works without it. Installed and running but ungranted
        // shows a single request button; the grant itself happens
        // inside Shizuku, this app never grants itself. Granted
        // adds the one-tap accessibility enable, the setup step a
        // normal app cannot do for itself.
        root.addView(section("Shizuku boost (optional)"));
        TextView boostText = new TextView(this);
        boostText.setText("Optional. With Shizuku installed, running, "
                + "and granted to this app, setup gets a one-tap "
                + "accessibility enable and session taps get a "
                + "shell-injection fallback when a node click fails. "
                + "The car surface does not use it, and nothing here "
                + "needs it.");
        styleText(boostText, 14, R.color.foreground, false);
        root.addView(boostText);
        boostStatus = new TextView(this);
        styleText(boostStatus, 13, R.color.muted, false);
        root.addView(boostStatus);
        boostRequestBtn = button("Request Shizuku access",
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                String err = ShizukuBoost.requestPermission(
                        MainActivity.this);
                Toast.makeText(MainActivity.this,
                        err == null
                                ? "Approve this app inside Shizuku"
                                : "Shizuku request: " + err,
                        Toast.LENGTH_LONG).show();
                refreshStatus();
            }
        });
        root.addView(boostRequestBtn);
        boostEnableBtn = button(
                "Enable accessibility service with Boost",
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                // Binder call off the UI thread; verify by reading
                // the setting back in-process before claiming it.
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String err = ShizukuBoost
                                .enableOwnAccessibility(
                                        MainActivity.this);
                        final boolean on = err == null
                                && isA11yEnabled();
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(MainActivity.this,
                                        on ? "Accessibility service enabled"
                                           : "Boost enable failed: "
                                                   + (err == null
                                                           ? "read-back missing"
                                                           : err),
                                        Toast.LENGTH_LONG).show();
                                refreshStatus();
                            }
                        });
                    }
                }, "shizuku-boost-enable-a11y").start();
            }
        });
        root.addView(boostEnableBtn);

        // v2.5.5: DYNAMIC avatar art. The picture Android Auto shows
        // for this app is YOUR Muse's avatar — pick an image of it
        // here (e.g. one saved/exported from your own Muse app) and
        // it is copied into this app's private storage and used as
        // the album art. Nothing personal is baked into the app:
        // until you pick one, a generic placeholder is shown.
        TextView avatarText = new TextView(this);
        avatarText.setText("\nYour Muse avatar (shown in the car): this is automatic. "
                + "Your Muse agent pushes your current avatar to this app and it applies "
                + "by itself, including after outfit changes. Sharing an avatar image to "
                + "this app also sets it. The picker below is only a fallback: pick an "
                + "image of your own Muse's avatar and this app will use it as its picture "
                + "in Android Auto. A new picture applies right away when the media "
                + "service is running, otherwise the next time it starts.");
        styleText(avatarText, 14, R.color.foreground, false);
        root.addView(avatarText);

        root.addView(button("Set your Muse avatar", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    pick.addCategory(Intent.CATEGORY_OPENABLE);
                    pick.setType("image/*");
                    startActivityForResult(pick, REQ_PICK_AVATAR);
                } catch (Throwable t) {
                    CrashLog.record(MainActivity.this, "pickAvatar", t);
                    Toast.makeText(MainActivity.this, "No image picker available", Toast.LENGTH_SHORT).show();
                }
            }
        }));
        root.addView(button("Use generic avatar (clear mine)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean ok = MuseAvatar.clear(MainActivity.this);
                if (DriveMediaService.active != null) DriveMediaService.active.refreshAlbumArt();
                Toast.makeText(MainActivity.this, ok ? "Back to the generic avatar" : "Nothing to clear", Toast.LENGTH_SHORT).show();
                refreshStatus();
            }
        }));

        root.addView(hairline());
        root.addView(section("Status"));
        status = new TextView(this);
        styleText(status, 13, R.color.muted, false);
        root.addView(status);

        TextView test = new TextView(this);
        test.setText("\nTest panel (same actions the car sends):");
        styleText(test, 13, R.color.muted, true);
        root.addView(test);

        root.addView(button("Talk to Muse / hang up (mic toggle)", new View.OnClickListener() {
            @Override public void onClick(View v) { SessionControl.toggleTalk(MainActivity.this); refreshStatus(); }
        }));
        root.addView(button("Unmute (mic live)", new View.OnClickListener() {
            @Override public void onClick(View v) { SessionControl.unmute(MainActivity.this); refreshStatus(); }
        }));
        root.addView(button("Mute", new View.OnClickListener() {
            @Override public void onClick(View v) { SessionControl.mute(MainActivity.this); refreshStatus(); }
        }));
        root.addView(button("Hang up", new View.OnClickListener() {
            @Override public void onClick(View v) { SessionControl.end(MainActivity.this); refreshStatus(); }
        }));

        // v2.3.1 diagnostics: if the app crashed / a guarded path
        // failed since last install, the trace is shown here so it
        // can be screenshotted back to Muse (no logcat access from
        // Muse's side — this panel IS the crash report).
        crashView = new TextView(this);
        styleText(crashView, 12, R.color.muted, false);
        root.addView(crashView);
        root.addView(button("Clear crash log", new View.OnClickListener() {
            @Override public void onClick(View v) { CrashLog.clear(MainActivity.this); refreshStatus(); }
        }));

        scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.canvas));
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        applyResponsiveLayout(getResources().getDisplayMetrics().widthPixels);
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int left;
                int top;
                int right;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets sys = insets.getInsets(
                            WindowInsets.Type.systemBars()
                                    | WindowInsets.Type.displayCutout());
                    left = sys.left;
                    top = sys.top;
                    right = sys.right;
                    bottom = sys.bottom;
                } else {
                    left = insets.getSystemWindowInsetLeft();
                    top = insets.getSystemWindowInsetTop();
                    right = insets.getSystemWindowInsetRight();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(left, top, right, bottom);
                int avail = v.getWidth() - left - right;
                if (avail > 0) applyResponsiveLayout(avail);
                return insets;
            }
        });
        scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                int avail = (right - left) - v.getPaddingLeft() - v.getPaddingRight();
                if (avail > 0) applyResponsiveLayout(avail);
            }
        });
        setContentView(scroll);
        scroll.requestApplyInsets();
        handleSharedAvatar(getIntent());
        // v2.2.1: start the media service AFTER the first frame, off
        // onCreate's critical path. A synchronous startService here
        // runs DriveMediaService.onCreate inline; if that init ever
        // throws on a given device build, the process dies before
        // this UI draws (the v2.2.0 "won't even open" failure).
        root.post(new Runnable() {
            @Override public void run() {
                try {
                    startService(new Intent(MainActivity.this, DriveMediaService.class));
                } catch (Exception e) {
                    // Degrade: the test panel still works without the service.
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_AVATAR) return;
        try {
            Uri uri = (data != null) ? data.getData() : null;
            if (resultCode != RESULT_OK || uri == null) return; // picker cancelled: nothing changes
            boolean ok = MuseAvatar.saveFromUri(this, uri);
            if (ok && DriveMediaService.active != null) DriveMediaService.active.refreshAlbumArt();
            Toast.makeText(this, ok ? "Your Muse avatar is set" : "That image could not be used", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            CrashLog.record(this, "onActivityResult(avatar)", t);
        }
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // v2.8.0: automatic avatar import, no picker needed.
        try {
            if (MuseAvatar.importExternal(this)
                    && DriveMediaService.active != null) {
                DriveMediaService.active.refreshAlbumArt();
            }
        } catch (Throwable t) {
            CrashLog.record(this, "onResume(avatar)", t);
        }
        refreshStatus();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleSharedAvatar(intent);
    }

    /** v2.8.0: ACTION_SEND image/* share target. Sharing an avatar
     *  image to this app sets it automatically. */
    private void handleSharedAvatar(Intent intent) {
        try {
            if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
            Uri uri = DriveReceiver.streamUri(intent);
            if (uri == null) return;
            boolean ok = MuseAvatar.saveFromUri(this, uri, MuseAvatar.SOURCE_AUTOMATIC);
            if (ok && DriveMediaService.active != null) {
                DriveMediaService.active.refreshAlbumArt();
            }
            Toast.makeText(this, ok ? "Your Muse avatar is set automatically"
                    : "That image could not be used", Toast.LENGTH_SHORT).show();
            refreshStatus();
        } catch (Throwable t) {
            CrashLog.record(this, "handleSharedAvatar", t);
        }
    }

    private void refreshStatus() {
        // v2.7.0 boost section: status always, buttons only in
        // the state where they can do something. Absent Shizuku
        // shows neither button, ever.
        try {
            if (boostStatus != null) {
                ShizukuBoost.State bs = ShizukuBoost.state(this);
                boostStatus.setText("\n" + ShizukuBoost.uiState(this));
                if (boostRequestBtn != null) {
                    boostRequestBtn.setVisibility(
                            bs.installed && bs.running && !bs.granted
                                    ? View.VISIBLE : View.GONE);
                }
                if (boostEnableBtn != null) {
                    boostEnableBtn.setVisibility(
                            bs.boostOn() && !isA11yEnabled()
                                    ? View.VISIBLE : View.GONE);
                }
                if (bs.boostOn()) ShizukuBoost.prewarm(this);
            }
        } catch (Throwable t) {
            CrashLog.record(this, "refreshBoost", t);
        }
        if (status == null) return;
        try {
            boolean a11y = DriveAccessibilityService.instance != null || isA11yEnabled();
            status.setText("\nStatus: accessibility " + (a11y ? "ON" : "OFF")
                    + " - mic " + (Mic.isMuted(this) ? "MUTED" : "live")
                    + " - session " + (SessionState.armed ? "armed" : "not armed")
                    + " - avatar " + MuseAvatar.sourceLabel(this)
                    + " - boost " + (ShizukuBoost.boostOn(this) ? "ON" : "off")
                    + (DriveMediaService.initFailed ? " - media service INIT FAILED" : ""));
        } catch (Throwable t) {
            CrashLog.record(this, "refreshStatus", t);
        }
        if (crashView != null) {
            String crash = CrashLog.read(this);
            crashView.setText(crash.length() == 0
                    ? "\nCrash log: empty (no crash recorded by v2.3.1+)."
                    : "\nLast recorded crash / failure: screenshot this for Muse:\n\n" + crash);
        }
    }

    private boolean isA11yEnabled() {
        try {
            String enabled = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            String mine = new ComponentName(this, DriveAccessibilityService.class).flattenToString();
            return enabled.contains(mine);
        } catch (Exception e) {
            return false;
        }
    }

    /** Header row (suite spec, Samsung form, Jonathan's correction
     *  2026-12-16): title left at 22sp medium, real action icons
     *  right on the same line, 44dp, scrolling with content. The
     *  spaces no-title rule does not carry to native apps, which
     *  have no Muse app bar. Refresh re-reads live status. */
    private View buildHeader(String titleText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(titleText);
        styleText(title, 22, R.color.foreground, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginEnd(dp(8));
        row.addView(title, titleLp);
        android.widget.ImageButton refreshBtn =
                new android.widget.ImageButton(this);
        android.graphics.drawable.Drawable icon = getDrawable(
                R.drawable.ic_header_refresh);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(getColor(R.color.foreground));
            refreshBtn.setImageDrawable(icon);
        }
        refreshBtn.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        refreshBtn.setContentDescription("Refresh status");
        int s = dp(44);
        refreshBtn.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        refreshBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refreshStatus(); }
        });
        row.addView(refreshBtn);
        return row;
    }

    private Button button(String label, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(getColor(R.color.foreground));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(getColor(R.color.selected));
        bg.setCornerRadius(dp(100));
        b.setBackground(bg);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        b.setOnClickListener(onClick);
        actionButtons.add(b);
        return b;
    }

    /** Applies Material 3 window size class rules for width:
     *  compact (<600dp) unchanged full width; medium (600-839dp),
     *  expanded (840-1199dp), and large (1200dp+) cap content at
     *  720dp centered with balanced side margins and content-sized
     *  buttons bounded to 180-360dp. */
    private void applyResponsiveLayout(int availableWidthPx) {
        if (contentRoot == null || availableWidthPx <= 0) return;
        float density = getResources().getDisplayMetrics().density;
        float widthDp = availableWidthPx / (density > 0f ? density : 1f);

        int bucket;
        int sideMarginPx;
        int vertPadPx;
        if (widthDp < BP_MEDIUM_DP) {
            bucket = 0; // compact
            sideMarginPx = 0;
            vertPadPx = dp(16);
        } else if (widthDp < BP_EXPANDED_DP) {
            bucket = 1; // medium
            sideMarginPx = dp(24);
            vertPadPx = dp(24);
        } else if (widthDp < BP_LARGE_DP) {
            bucket = 2; // expanded
            sideMarginPx = dp(32);
            vertPadPx = dp(24);
        } else {
            bucket = 3; // large
            sideMarginPx = dp(40);
            vertPadPx = dp(32);
        }

        int targetContentWidthPx = (bucket == 0)
                ? FrameLayout.LayoutParams.MATCH_PARENT
                : Math.min(Math.max(1, availableWidthPx - 2 * sideMarginPx),
                        dp(CONTENT_MAX_WIDTH_DP));

        if (bucket == lastAppliedBucket && targetContentWidthPx == lastAppliedWidthPx) {
            return;
        }
        lastAppliedBucket = bucket;
        lastAppliedWidthPx = targetContentWidthPx;

        FrameLayout.LayoutParams rootLp =
                (FrameLayout.LayoutParams) contentRoot.getLayoutParams();
        if (rootLp == null) {
            rootLp = new FrameLayout.LayoutParams(
                    targetContentWidthPx, FrameLayout.LayoutParams.WRAP_CONTENT);
        }
        rootLp.width = targetContentWidthPx;
        rootLp.height = FrameLayout.LayoutParams.WRAP_CONTENT;
        rootLp.gravity = (bucket == 0) ? Gravity.NO_GRAVITY : Gravity.CENTER_HORIZONTAL;
        contentRoot.setLayoutParams(rootLp);

        if (bucket == 0) {
            int pad = dp(16);
            contentRoot.setPadding(pad, vertPadPx, pad, vertPadPx);
        } else {
            contentRoot.setPadding(0, vertPadPx, 0, vertPadPx);
        }

        boolean wide = bucket > 0;
        int minBtnW = wide ? dp(BUTTON_MIN_WIDTH_DP) : 0;
        int maxBtnW = wide ? dp(BUTTON_MAX_WIDTH_DP) : Integer.MAX_VALUE;
        int btnPadH = wide ? dp(24) : dp(16);
        int btnPadV = wide ? dp(10) : 0;
        for (int i = 0; i < actionButtons.size(); i++) {
            Button b = actionButtons.get(i);
            b.setMinWidth(minBtnW);
            b.setMinimumWidth(minBtnW);
            b.setMaxWidth(maxBtnW);
            b.setMinHeight(dp(48));
            b.setMinimumHeight(dp(48));
            b.setPadding(btnPadH, btnPadV, btnPadH, btnPadV);
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) b.getLayoutParams();
            if (lp != null) {
                lp.width = wide
                        ? LinearLayout.LayoutParams.WRAP_CONTENT
                        : LinearLayout.LayoutParams.MATCH_PARENT;
                lp.height = wide
                        ? LinearLayout.LayoutParams.WRAP_CONTENT
                        : dp(48);
                lp.gravity = wide ? Gravity.START : Gravity.NO_GRAVITY;
                b.setLayoutParams(lp);
            }
        }
    }
    // Muse Android suite design system (Dec 14, 2026): canvas, card,
    // selected pill actions, hairline rows, 22sp title, 14sp body.
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private void styleText(TextView t, int sp, int colorRes, boolean medium) {
        t.setTextSize(sp);
        t.setTextColor(getColor(colorRes));
        if (medium) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
    }
    private android.view.View hairline() {
        android.view.View v = new android.view.View(this);
        v.setBackgroundColor(getColor(R.color.hairline));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.topMargin = dp(16); lp.bottomMargin = dp(16);
        v.setLayoutParams(lp);
        return v;
    }
    private TextView section(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        styleText(t, 13, R.color.muted, true);
        t.setPadding(0, dp(8), 0, dp(8));
        return t;
    }

}
