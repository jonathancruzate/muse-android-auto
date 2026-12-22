package com.jonathancruzate.metamuseandroidauto;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/** Dynamic Muse avatar art (v2.5.5), automatic since v2.8.0.
 *
 *  The album art for this app is the CURRENT USER'S Muse avatar,
 *  never a specific person's image baked into the source. Resolution
 *  order (degrade-never-crash at every step):
 *
 *    1. AUTOMATIC (v2.8.0): an image dropped into the app-specific
 *       external files dir (getExternalFilesDir(null)/muse_avatar.jpg,
 *       no permission needed) is imported into app-private storage
 *       on media service start, MainActivity resume, and every
 *       refreshAlbumArt(). The exported SET_AVATAR broadcast (see
 *       DriveReceiver) and ACTION_SEND share target set it with no
 *       picker and no UI. tools/push-avatar.py is the agent lane:
 *       it pushes the current avatar over ADB, broadcasts
 *       SET_AVATAR, and verifies the avatar_status.txt receipt this
 *       class writes next to the drop file.
 *    2. MANUAL fallback: MainActivity's "Set your Muse avatar"
 *       picker. An explicit pick (or clear) deletes any pending
 *       automatic drop file, so the user's explicit choice is not
 *       instantly reverted by the next auto-import; a later
 *       automatic push reapplies, which is intended.
 *    3. BUILD-TIME: build.sh's optional MUSE_AVATAR_FILE injection
 *       swaps the bundled art for one build only and restores the
 *       generic source afterwards. Never changes what is committed.
 *    4. GENERIC fallback: the bundled res/drawable-nodpi/album_art.jpg,
 *       a non-person "M" placeholder that ships in the source tree.
 *
 *  The Muse app exposes no avatar API or intent (REA-FINDINGS.md),
 *  so automatic means: whoever legitimately holds the current
 *  avatar image (the user's Muse agent, a share sheet, Device
 *  Assistance, ADB) hands it to this app through the lanes above,
 *  and the app applies it by itself. No picker, no permission.
 */
public final class MuseAvatar {

    public static final String FILE_NAME = "muse_avatar.jpg";
    public static final String STATUS_NAME = "avatar_status.txt";

    private static final int SIZE = 512;
    private static final int MAX_SOURCE_BYTES = 20 * 1024 * 1024;
    private static final int MAX_DECODE_DIM = 2048;
    private static final String PREFS = "muse_avatar";
    private static final String KEY_SOURCE = "source";
    private static final String KEY_SOURCE_SHA = "source_sha256";

    public static final String SOURCE_AUTOMATIC = "automatic";
    public static final String SOURCE_MANUAL = "manual";

    private MuseAvatar() {}

    public static File file(Context ctx) {
        return new File(ctx.getFilesDir(), FILE_NAME);
    }

    public static File externalFile(Context ctx) {
        try {
            File dir = ctx.getExternalFilesDir(null);
            return dir == null ? null : new File(dir, FILE_NAME);
        } catch (Throwable t) {
            return null;
        }
    }

    public static File statusFile(Context ctx) {
        try {
            File dir = ctx.getExternalFilesDir(null);
            return dir == null ? null : new File(dir, STATUS_NAME);
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean hasCustom(Context ctx) {
        try { return file(ctx).isFile() && file(ctx).length() > 0; }
        catch (Throwable t) { return false; }
    }

    public static String sourceLabel(Context ctx) {
        if (!hasCustom(ctx)) return "generic";
        try {
            String s = prefs(ctx).getString(KEY_SOURCE, null);
            if (SOURCE_AUTOMATIC.equals(s)) return "automatic";
        } catch (Throwable ignored) {}
        return "yours (custom)";
    }

    public static Bitmap load(Context ctx) {
        try {
            File f = file(ctx);
            if (f.isFile() && f.length() > 0) {
                FileInputStream in = new FileInputStream(f);
                try {
                    Bitmap b = BitmapFactory.decodeStream(in);
                    if (b != null) return b;
                } finally { in.close(); }
            }
        } catch (Throwable t) {
            CrashLog.record(ctx, "MuseAvatar.load(custom)", t);
        }
        try {
            return BitmapFactory.decodeResource(ctx.getResources(), R.drawable.album_art);
        } catch (Throwable t) {
            CrashLog.record(ctx, "MuseAvatar.load(bundled)", t);
            return null;
        }
    }

    /** v2.8.0 automatic import. Returns true when internal art changed. */
    public static boolean importExternal(Context ctx) {
        try {
            File drop = externalFile(ctx);
            if (drop == null || !drop.isFile() || drop.length() == 0) return false;
            if (drop.length() > MAX_SOURCE_BYTES) {
                writeReceipt(ctx, "error_too_large", null);
                return false;
            }
            String dropSha = sha256(drop);
            if (dropSha == null) return false;
            String lastSha = null;
            String lastSource = null;
            try {
                lastSha = prefs(ctx).getString(KEY_SOURCE_SHA, null);
                lastSource = prefs(ctx).getString(KEY_SOURCE, null);
            } catch (Throwable ignored) {}
            if (dropSha.equals(lastSha) && SOURCE_AUTOMATIC.equals(lastSource)
                    && hasCustom(ctx)) {
                writeReceipt(ctx, "unchanged", dropSha);
                return false;
            }
            byte[] bytes = readAll(drop);
            if (bytes == null) {
                writeReceipt(ctx, "error_read", dropSha);
                return false;
            }
            Bitmap src = decodeCapped(bytes);
            if (src == null) {
                writeReceipt(ctx, "error_not_an_image", dropSha);
                return false;
            }
            if (!saveBitmap(ctx, src)) {
                writeReceipt(ctx, "error_save", dropSha);
                return false;
            }
            remember(ctx, SOURCE_AUTOMATIC, dropSha);
            writeReceipt(ctx, "imported", dropSha);
            return true;
        } catch (Throwable t) {
            CrashLog.record(ctx, "MuseAvatar.importExternal", t);
            return false;
        }
    }

    public static boolean saveFromUri(Context ctx, Uri uri, String source) {
        try {
            InputStream in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) return false;
            byte[] bytes;
            try { bytes = readAll(in); } finally { in.close(); }
            if (bytes == null || bytes.length == 0) return false;
            Bitmap src = decodeCapped(bytes);
            if (src == null) return false;
            if (!saveBitmap(ctx, src)) return false;
            String sha = sha256(bytes);
            deleteDrop(ctx);
            remember(ctx, source, sha);
            writeReceipt(ctx, "imported", sha);
            return true;
        } catch (Throwable t) {
            CrashLog.record(ctx, "MuseAvatar.saveFromUri", t);
            return false;
        }
    }

    public static boolean saveFromUri(Context ctx, Uri uri) {
        return saveFromUri(ctx, uri, SOURCE_MANUAL);
    }

    public static boolean clear(Context ctx) {
        boolean ok = true;
        try {
            File f = file(ctx);
            if (f.exists() && !f.delete()) ok = false;
        } catch (Throwable t) {
            CrashLog.record(ctx, "MuseAvatar.clear", t);
            ok = false;
        }
        deleteDrop(ctx);
        try {
            File s = statusFile(ctx);
            if (s != null && s.exists()) s.delete();
        } catch (Throwable ignored) {}
        try { prefs(ctx).edit().clear().apply(); } catch (Throwable ignored) {}
        return ok;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void remember(Context ctx, String source, String sourceSha) {
        try {
            prefs(ctx).edit()
                    .putString(KEY_SOURCE, source)
                    .putString(KEY_SOURCE_SHA, sourceSha)
                    .apply();
        } catch (Throwable ignored) {}
    }

    private static void deleteDrop(Context ctx) {
        try {
            File drop = externalFile(ctx);
            if (drop != null && drop.exists()) drop.delete();
        } catch (Throwable ignored) {}
    }

    private static void writeReceipt(Context ctx, String result, String sourceSha) {
        try {
            File s = statusFile(ctx);
            if (s == null) return;
            String internalSha = hasCustom(ctx) ? sha256(file(ctx)) : null;
            String body = "result=" + result + "\n"
                    + "source=" + sourceLabel(ctx) + "\n"
                    + "source_sha256=" + (sourceSha == null ? "" : sourceSha) + "\n"
                    + "internal_sha256=" + (internalSha == null ? "" : internalSha) + "\n"
                    + "timestamp_ms=" + System.currentTimeMillis() + "\n";
            File tmp = new File(s.getParentFile(), STATUS_NAME + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            try { fos.write(body.getBytes("UTF-8")); } finally { fos.close(); }
            if (!tmp.renameTo(s)) {
                FileOutputStream direct = new FileOutputStream(s);
                try { direct.write(body.getBytes("UTF-8")); } finally { direct.close(); }
                tmp.delete();
            }
        } catch (Throwable t) {
            CrashLog.record(ctx, "MuseAvatar.writeReceipt", t);
        }
    }

    private static Bitmap decodeCapped(byte[] bytes) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= MAX_DECODE_DIM
                || bounds.outHeight / (sample * 2) >= MAX_DECODE_DIM) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
    }

    private static boolean saveBitmap(Context ctx, Bitmap src) {
        try {
            int side = Math.min(src.getWidth(), src.getHeight());
            if (side <= 0) return false;
            int x = (src.getWidth() - side) / 2;
            int y = (src.getHeight() - side) / 2;
            Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(src, new Rect(x, y, x + side, y + side),
                    new Rect(0, 0, SIZE, SIZE), paint);
            File tmp = new File(ctx.getFilesDir(), FILE_NAME + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            try { out.compress(Bitmap.CompressFormat.JPEG, 90, fos); }
            finally { fos.close(); }
            if (!tmp.renameTo(file(ctx))) {
                if (!file(ctx).exists()) return false;
            }
            return true;
        } catch (Throwable t) {
            CrashLog.record(ctx, "MuseAvatar.saveBitmap", t);
            return false;
        }
    }

    private static byte[] readAll(File f) {
        try {
            FileInputStream in = new FileInputStream(f);
            try { return readAll(in); } finally { in.close(); }
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_SOURCE_BYTES) return null;
        }
        return out.toByteArray();
    }

    private static String sha256(File f) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            FileInputStream in = new FileInputStream(f);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            } finally { in.close(); }
            return hex(md.digest());
        } catch (Throwable t) {
            return null;
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Throwable t) {
            return null;
        }
    }

    private static String hex(byte[] digest) {
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }
}
