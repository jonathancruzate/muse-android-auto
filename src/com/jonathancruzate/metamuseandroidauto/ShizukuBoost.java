package com.jonathancruzate.metamuseandroidauto;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.Parcel;
import android.view.KeyEvent;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/**
 * ShizukuBoost, v2.7.0: the OPTIONAL Shizuku boost (suite pattern:
 * Device Assistance v1.57.0, adapted honestly for this app).
 *
 * What shell privilege actually buys here, and what it does not:
 * - Buys: one-tap enable of this app's own accessibility service
 *   during phone setup (a normal app cannot write that secure
 *   setting, so setup otherwise means a trip through Android
 *   Settings), and shell input injection as a fallback when an
 *   accessibility node click fails (voice button, mute control,
 *   end-call control, plus Back/Home in the end-call fallback
 *   chain).
 * - Does not buy: anything on the car host surface. The Android
 *   Auto media template and transport callbacks are owned by the
 *   car host; Android Auto developer settings (Unknown sources)
 *   live in Google Play services. It also cannot dismiss a secure
 *   keyguard, and it does not replace the accessibility service,
 *   which is still what finds Muse's controls on screen.
 *
 * Guardrails: the app works fully without Shizuku. Absent means a
 * quiet "Boost: off" line and zero behavior change, no prompt and
 * no nag. Installed and running but ungranted shows one request
 * button; the grant itself is the user's tap inside Shizuku and
 * the app never grants itself. Narrow UserService verbs only
 * (BoostUserService), no generic shell passthrough ever. Every
 * boosted call that cannot run returns a typed reason and the
 * caller falls back to the accessibility path.
 */
public final class ShizukuBoost {
    private ShizukuBoost() {}

    public static final String SHIZUKU_PKG =
            "moe.shizuku.privileged.api";

    // ---- detection ----------------------------------------------------

    public static final class State {
        public boolean installed;
        public boolean running;
        public boolean granted;
        public String shizukuVersion = "";
        public int serverVersion = -1;
        public int uid = -1;
        public boolean boostOn() {
            return installed && running && granted;
        }
    }

    /** Live detection; never throws, never prompts. */
    public static State state(Context ctx) {
        State s = new State();
        try {
            s.shizukuVersion = ctx.getPackageManager()
                    .getPackageInfo(SHIZUKU_PKG, 0).versionName;
            s.installed = true;
        } catch (PackageManager.NameNotFoundException e) {
            return s;
        } catch (Exception ignored) {
            return s;
        }
        try {
            s.running = Shizuku.pingBinder();
        } catch (Exception ignored) {
            s.running = false;
        }
        if (s.running) {
            try {
                s.granted = Shizuku.checkSelfPermission()
                        == PackageManager.PERMISSION_GRANTED;
            } catch (Exception ignored) {}
            try { s.serverVersion = Shizuku.getVersion(); }
            catch (Exception ignored) {}
            try { s.uid = Shizuku.getUid(); }
            catch (Exception ignored) {}
        }
        return s;
    }

    public static boolean boostOn(Context ctx) {
        return state(ctx).boostOn();
    }

    /** UI text for MainActivity's Boost section. Quiet when absent. */
    public static String uiState(Context ctx) {
        State s = state(ctx);
        StringBuilder sb = new StringBuilder();
        if (!s.installed) {
            sb.append("Boost: off (Shizuku not installed, optional, "
                    + "everything works without it)\n");
            return sb.toString();
        }
        sb.append("Shizuku: installed ").append(s.shizukuVersion)
                .append('\n');
        sb.append("Server: ")
                .append(s.running ? "RUNNING" : "not running")
                .append('\n');
        sb.append("Access for this app: ")
                .append(s.granted ? "GRANTED" : "not granted")
                .append('\n');
        sb.append("Boost: ")
                .append(s.boostOn() ? "ON" : "off").append('\n');
        if (s.running) {
            sb.append("Server version: ").append(s.serverVersion)
                    .append(", uid: ").append(s.uid).append('\n');
        }
        return sb.toString();
    }

    /**
     * One-tap grant REQUEST (the UI button). This only asks; the
     * user approves in Shizuku. The app never grants itself.
     * Returns a typed reason when a request cannot be made, null
     * when the request was sent.
     */
    public static String requestPermission(Context ctx) {
        State s = state(ctx);
        if (!s.installed) return "shizuku_not_installed";
        if (!s.running) return "shizuku_not_running";
        if (s.granted) return "already_granted";
        try {
            Shizuku.requestPermission(2701);
            return null;
        } catch (Exception e) {
            return "request_failed:"
                    + e.getClass().getSimpleName();
        }
    }

    // ---- UserService binding -------------------------------------------

    private static volatile IBinder serviceBinder;
    private static volatile boolean binding;
    private static CountDownLatch bindLatch;

    private static final ServiceConnection CONNECTION =
            new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name,
                                       IBinder service) {
            serviceBinder = service;
            binding = false;
            CountDownLatch l = bindLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            serviceBinder = null;
            binding = false;
        }
    };

    private static Shizuku.UserServiceArgs args(Context ctx) {
        return new Shizuku.UserServiceArgs(new ComponentName(
                ctx.getPackageName(), BoostUserService.class.getName()))
                .daemon(false)
                .tag("auto-boost")
                .version(1)
                .processNameSuffix("boost");
    }

    /**
     * Warm the UserService binding off the caller's thread, so a
     * later boosted tap does not pay bind latency inside a hunt.
     * No-op when the boost is off. Safe to call repeatedly.
     */
    public static void prewarm(final Context ctx) {
        try {
            final Context app = ctx.getApplicationContext();
            if (!boostOn(app)) return;
            IBinder b = serviceBinder;
            if (b != null && b.isBinderAlive()) return;
            new Thread(new Runnable() {
                @Override public void run() {
                    service(app, 5000);
                }
            }, "shizuku-boost-prewarm").start();
        } catch (Throwable ignored) {}
    }

    /** Bound UserService binder, binding on first use. Null when
     *  the boost is off or binding fails or times out. */
    private static IBinder service(Context ctx, long waitMs) {
        IBinder b = serviceBinder;
        if (b != null && b.isBinderAlive()) return b;
        serviceBinder = null;
        if (!boostOn(ctx)) return null;
        synchronized (ShizukuBoost.class) {
            b = serviceBinder;
            if (b != null && b.isBinderAlive()) return b;
            if (!binding) {
                binding = true;
                bindLatch = new CountDownLatch(1);
                try {
                    Shizuku.bindUserService(args(ctx), CONNECTION);
                } catch (Exception e) {
                    binding = false;
                    return null;
                }
            }
        }
        try {
            CountDownLatch l = bindLatch;
            if (l != null) {
                l.await(waitMs, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        b = serviceBinder;
        return (b != null && b.isBinderAlive()) ? b : null;
    }

    /** One narrow verb over the UserService binder. Returns the
     *  service detail string; ok[0] carries success. Null return
     *  means boost unavailable, and the caller falls back. */
    private static String call(Context ctx, int tx, int[] ints,
                               long waitMs, boolean[] ok) {
        IBinder b = service(ctx, waitMs);
        if (b == null) return null;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(BoostUserService.DESCRIPTOR);
            if (ints != null) for (int v : ints) data.writeInt(v);
            if (!b.transact(tx, data, reply, 0)) return null;
            reply.readException();
            ok[0] = reply.readInt() == 1;
            return reply.readString();
        } catch (Exception e) {
            serviceBinder = null;
            ok[0] = false;
            return "boost_call_failed:"
                    + e.getClass().getSimpleName();
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    // ---- boosted verbs ---------------------------------------------------

    /**
     * Tap in screen pixels via shell injection. Null on success; a
     * typed reason when the boost cannot run it, in which case the
     * caller keeps the accessibility result. The bind wait is
     * short (800 ms): hunts retry on a 900 ms cadence, so a cold
     * binder misses one attempt instead of stalling the main
     * thread, and prewarm() normally has it bound already.
     */
    public static String tapPx(Context ctx, int x, int y) {
        boolean[] ok = {false};
        String detail = call(ctx, BoostUserService.TX_TAP,
                new int[]{x, y}, 800, ok);
        if (detail == null) return "shizuku_unavailable";
        return ok[0] ? null : detail;
    }

    /** Back or Home via shell injection, for the end-call fallback
     *  chain. Null on success, typed reason otherwise. */
    public static String key(Context ctx, String name) {
        int code;
        if ("back".equals(name)) {
            code = KeyEvent.KEYCODE_BACK;
        } else if ("home".equals(name)) {
            code = KeyEvent.KEYCODE_HOME;
        } else {
            return "shizuku_key_unsupported";
        }
        boolean[] ok = {false};
        String detail = call(ctx, BoostUserService.TX_KEY,
                new int[]{code}, 800, ok);
        if (detail == null) return "shizuku_unavailable";
        return ok[0] ? null : detail;
    }

    /**
     * One-tap setup: enable this app's own accessibility service
     * through the shell process. Explicit user tap only, from
     * MainActivity. Null on success, typed reason otherwise. The
     * caller verifies by reading the setting back in-process.
     */
    public static String enableOwnAccessibility(Context ctx) {
        boolean[] ok = {false};
        String detail = call(ctx, BoostUserService.TX_ENABLE_A11Y,
                null, 5000, ok);
        if (detail == null) return "shizuku_unavailable";
        return ok[0] ? null : detail;
    }
}
