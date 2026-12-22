package com.jonathancruzate.metamuseandroidauto;

import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.lang.reflect.Method;

import rikka.shizuku.SystemServiceHelper;

/**
 * BoostUserService, v2.7.0: the Shizuku UserService half of the
 * OPTIONAL Shizuku boost (suite pattern: Device Assistance
 * v1.57.0, docs/v2.7.0-shizuku-boost-2026-12-22.md in the project
 * tree).
 *
 * Shizuku instantiates this class in a shell-identity process
 * (uid 2000 when Shizuku was started over wireless debugging) and
 * hands its binder to ShizukuBoost in the app process. The surface
 * is deliberately NARROW: four fixed verbs (ping, tap one point,
 * Back or Home key, enable this app's own accessibility service).
 * There is no shell verb, no argv, no package argument, no
 * reflection-by-name verb. The accessibility component and the
 * two keycodes are hardcoded and re-checked here, so this process
 * never trusts the caller.
 *
 * Honest bound: the car host surface gains nothing from shell
 * privilege. The media template, the transport callbacks, and
 * Android Auto developer settings are owned by the car host and
 * Google Play services. The boost only helps phone-side setup
 * (one-tap accessibility enable) and phone-side session taps
 * (shell input injection when an accessibility node click fails).
 * It cannot dismiss a secure keyguard and it does not replace
 * the accessibility service, which is still what finds Muse's
 * voice, mute, and end-call controls.
 *
 * Hand-written Binder stub (the raw build has no AIDL step): the
 * descriptor and transaction codes below are the whole contract,
 * shared with ShizukuBoost through these constants.
 */
public class BoostUserService extends Binder {

    public static final String DESCRIPTOR =
            "com.jonathancruzate.metamuseandroidauto.IBoostService";
    public static final int TX_PING = IBinder.FIRST_CALL_TRANSACTION;
    public static final int TX_TAP = IBinder.FIRST_CALL_TRANSACTION + 1;
    public static final int TX_KEY = IBinder.FIRST_CALL_TRANSACTION + 2;
    public static final int TX_ENABLE_A11Y =
            IBinder.FIRST_CALL_TRANSACTION + 3;
    /** Shizuku's reserved UserService destroy transaction. */
    private static final int TX_DESTROY = 16777114;

    /** The only accessibility service this verb may ever enable:
     *  this app's own, hardcoded, never caller-supplied. */
    static final String OWN_A11Y_COMPONENT =
            "com.jonathancruzate.metamuseandroidauto"
                    + "/com.jonathancruzate.metamuseandroidauto"
                    + ".DriveAccessibilityService";
    /** Short flattened form Settings may already hold. */
    private static final String OWN_A11Y_SHORT =
            "com.jonathancruzate.metamuseandroidauto"
                    + "/.DriveAccessibilityService";

    @SuppressWarnings("unused")
    private final Context context;

    /** Shizuku instantiates with a Context constructor. */
    public BoostUserService(Context context) {
        this.context = context;
        attachInterface(null, DESCRIPTOR);
    }

    /** Called by Shizuku when the service is unbound for good. */
    public void destroy() {
        System.exit(0);
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply,
                                 int flags) throws RemoteException {
        if (code == TX_DESTROY) {
            destroy();
            return true;
        }
        if (code < TX_PING || code > TX_ENABLE_A11Y) {
            return super.onTransact(code, data, reply, flags);
        }
        data.enforceInterface(DESCRIPTOR);
        String detail;
        boolean ok;
        try {
            switch (code) {
                case TX_PING:
                    detail = "uid=" + android.os.Process.myUid()
                            + " pid=" + android.os.Process.myPid();
                    ok = true;
                    break;
                case TX_TAP: {
                    int x = data.readInt(), y = data.readInt();
                    detail = tap(x, y);
                    ok = detail == null;
                    if (ok) detail = "injected tap " + x + "," + y;
                    break;
                }
                case TX_KEY: {
                    int keyCode = data.readInt();
                    detail = key(keyCode);
                    ok = detail == null;
                    if (ok) detail = "injected key " + keyCode;
                    break;
                }
                case TX_ENABLE_A11Y:
                    detail = enableOwnAccessibility();
                    ok = detail == null;
                    if (ok) detail = "accessibility enabled: "
                            + OWN_A11Y_COMPONENT;
                    break;
                default:
                    detail = "unknown verb";
                    ok = false;
            }
        } catch (Exception e) {
            ok = false;
            detail = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        if (reply != null) {
            reply.writeNoException();
            reply.writeInt(ok ? 1 : 0);
            reply.writeString(detail == null ? "" : detail);
        }
        return true;
    }

    // ---- enable own accessibility service (setup simplification) ----

    /**
     * Append this app's own accessibility component to
     * Settings.Secure ENABLED_ACCESSIBILITY_SERVICES, preserving
     * every service already enabled, and set ACCESSIBILITY_ENABLED.
     * Shell identity may write secure settings; a normal app may
     * not, which is why setup otherwise means a trip through
     * Android Settings. Runs only from the explicit one-tap button
     * in MainActivity, only when the boost is granted. Idempotent.
     * Null on success, typed reason otherwise.
     */
    private String enableOwnAccessibility() {
        try {
            android.content.ContentResolver cr =
                    context.getContentResolver();
            String current = Settings.Secure.getString(cr,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            String next;
            if (current == null || current.length() == 0) {
                next = OWN_A11Y_COMPONENT;
            } else if (containsComponent(current)) {
                next = current;
            } else {
                next = current + ":" + OWN_A11Y_COMPONENT;
            }
            boolean wroteList = Settings.Secure.putString(cr,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next);
            boolean wroteFlag = Settings.Secure.putInt(cr,
                    Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            if (!wroteList || !wroteFlag) {
                return "secure_settings_write_refused";
            }
            String readBack = Settings.Secure.getString(cr,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (readBack == null || !containsComponent(readBack)) {
                return "secure_settings_readback_missing";
            }
            return null;
        } catch (Exception e) {
            return "enable_a11y_failed:"
                    + e.getClass().getSimpleName();
        }
    }

    private static boolean containsComponent(String list) {
        for (String part : list.split(":")) {
            if (OWN_A11Y_COMPONENT.equals(part)
                    || OWN_A11Y_SHORT.equals(part)) {
                return true;
            }
        }
        return false;
    }

    // ---- input injection (shell identity holds INJECT_EVENTS) ----

    private Object inputManager;
    private Method injectMethod;

    private synchronized boolean ensureInput() {
        if (injectMethod != null) return true;
        // Route A: IInputManager system service binder.
        try {
            IBinder b = SystemServiceHelper.getSystemService("input");
            Class<?> stub = Class.forName(
                    "android.hardware.input.IInputManager$Stub");
            Method asInterface = stub.getMethod("asInterface",
                    IBinder.class);
            Object mgr = asInterface.invoke(null, b);
            Method m = mgr.getClass().getMethod("injectInputEvent",
                    android.view.InputEvent.class, int.class);
            m.setAccessible(true);
            inputManager = mgr;
            injectMethod = m;
            return true;
        } catch (Exception ignored) {}
        // Route B: InputManager.getInstance() (hidden static).
        try {
            Class<?> cls = Class.forName(
                    "android.hardware.input.InputManager");
            Method getInstance = cls.getDeclaredMethod("getInstance");
            getInstance.setAccessible(true);
            Object mgr = getInstance.invoke(null);
            Method m = cls.getDeclaredMethod("injectInputEvent",
                    android.view.InputEvent.class, int.class);
            m.setAccessible(true);
            inputManager = mgr;
            injectMethod = m;
            return true;
        } catch (Exception ignored) {}
        return false;
    }

    private boolean inject(android.view.InputEvent ev, int mode) {
        if (!ensureInput()) return false;
        try {
            Object r = injectMethod.invoke(inputManager, ev, mode);
            return !(r instanceof Boolean) || (Boolean) r;
        } catch (Exception e) {
            return false;
        }
    }

    private static MotionEvent motion(long down, long at, int action,
                                      float x, float y) {
        MotionEvent ev = MotionEvent.obtain(down, at, action, x, y, 0);
        ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        return ev;
    }

    /** Null on success, typed reason otherwise. */
    private String tap(int x, int y) {
        long now = android.os.SystemClock.uptimeMillis();
        // Mode 1 = INJECT_INPUT_EVENT_MODE_WAIT_FOR_RESULT.
        boolean down = inject(motion(now, now,
                MotionEvent.ACTION_DOWN, x, y), 1);
        boolean up = inject(motion(now, now + 60,
                MotionEvent.ACTION_UP, x, y), 1);
        return (down && up) ? null : "inject_refused";
    }

    /** Back and Home only. The end-call fallback chain is the one
     *  caller; no other keycode is reachable through this binder. */
    private String key(int keyCode) {
        if (keyCode != KeyEvent.KEYCODE_BACK
                && keyCode != KeyEvent.KEYCODE_HOME) {
            return "key_not_allowlisted";
        }
        long now = android.os.SystemClock.uptimeMillis();
        boolean down = inject(new KeyEvent(now, now,
                KeyEvent.ACTION_DOWN, keyCode, 0), 1);
        boolean up = inject(new KeyEvent(now, now + 40,
                KeyEvent.ACTION_UP, keyCode, 0), 1);
        return (down && up) ? null : "inject_refused";
    }
}
