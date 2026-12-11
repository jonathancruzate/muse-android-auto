package com.jonathancruzate.metamuseandroidauto;

/** Process-wide session state for Muse for Android Auto v2.
 *
 *  armed: a Muse voice session is (observed) live. It gates ONLY
 *  the volume-key interception — the accessibility service
 *  consumes volume keys while a session is armed, so everyday
 *  volume behavior is untouched the rest of the day.
 *  micMuted: last known system microphone mute state.
 *
 *  NO STORED STATE (v2.5.8, Jonathan's order 2026-12-11 — the
 *  same fix as Muse Voice Mode Shortcut v1.9.0): up to v2.5.7
 *  `armed` was PERSISTED (SharedPreferences `muse_drive_session`)
 *  and toggleTalk() decided its direction from that persisted
 *  copy — "the same persisted-toggle model as the Muse Voice
 *  Mode Shortcut app", as the old comment here proudly said.
 *  That model is the bug: the persisted flag is a stale copy of
 *  a fact the phone already knows, and it diverged whenever a
 *  session ended outside this app (hang-up on Muse's own UI,
 *  Muse crashing), leaving the next microphone press to run the
 *  wrong half of the toggle. Since v2.5.8:
 *    - toggleTalk() stores and consults NOTHING: it opens Muse
 *      and the accessibility service decides from the live Muse
 *      window (session UI present -> end it; absent -> start it).
 *    - `armed` is in-memory only and observation-derived: the
 *      accessibility service sets it when it sees the session UI
 *      (or its start tap lands) and clears it when it sees Muse
 *      without a session, when a session ends, or when the toggle
 *      hunt ends one. It is never written to disk, so a process
 *      restart starts it at "not armed" and the next Muse window
 *      observation re-derives it — a restart can only lose the
 *      volume-key gate briefly, never invert a toggle.
 *    - awaitingToggle / toggleDecided / toggleEnding are the
 *      per-trigger hunt flags for the stateless toggle, cleared
 *      when the hunt resolves. */
public final class SessionState {
    public static volatile boolean armed = false;
    public static volatile boolean micMuted = false;
    /** v2.1: set by talk() — the accessibility service is hunting
     *  Muse's in-app voice button to tap it (URI deep links into
     *  Muse voice are TrustedCaller-gated, so the session is
     *  started by opening Muse and tapping its own button). */
    public static volatile boolean awaitingVoiceTap = false;

    /** v2.5.8: the stateless toggle hunt (see class doc). */
    public static volatile boolean awaitingToggle = false;
    public static volatile boolean toggleDecided = false;
    public static volatile boolean toggleEnding = false;

    private SessionState() {}

    /** Set the observed session-active flag (memory only). */
    public static void setArmed(boolean value) {
        armed = value;
    }

    /** Clear the per-trigger toggle hunt flags. */
    public static void clearToggleHunt() {
        awaitingToggle = false;
        toggleDecided = false;
        toggleEnding = false;
    }
}
