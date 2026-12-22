package com.jonathancruzate.metamuseandroidauto;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Entry point for notification-action taps and, since v2.8.0, the
 *  automatic avatar lanes. Session actions route to SessionControl
 *  (in-app since v2; no MacroDroid).
 *
 *  SET_AVATAR (exported, no UI): with a granted image URI in
 *  EXTRA_STREAM, ClipData, or the intent data, that image becomes
 *  the album art; with no extras, the external drop file
 *  (getExternalFilesDir(null)/muse_avatar.jpg) is imported now.
 *  CLEAR_AVATAR removes the set art and any pending drop file.
 *  Any app can send these; all they can change is this album art. */
public class DriveReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        try { onReceiveInner(context, intent); }
        catch (Throwable t) { CrashLog.record(context, "DriveReceiver.onReceive", t); }
    }

    private void onReceiveInner(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String a = intent.getAction();
        if (DriveActions.ACTION_TALK.equals(a)) {
            SessionControl.toggleTalk(context);
        } else if (DriveActions.ACTION_MUTE.equals(a)) {
            SessionControl.mute(context);
        } else if (DriveActions.ACTION_UNMUTE.equals(a)) {
            SessionControl.unmute(context);
        } else if (DriveActions.ACTION_END.equals(a)) {
            SessionControl.end(context);
        } else if (DriveActions.ACTION_SET_AVATAR.equals(a)) {
            Uri uri = streamUri(intent);
            if (uri != null) {
                MuseAvatar.saveFromUri(context, uri, MuseAvatar.SOURCE_AUTOMATIC);
            } else {
                MuseAvatar.importExternal(context);
            }
            refreshArt();
        } else if (DriveActions.ACTION_CLEAR_AVATAR.equals(a)) {
            MuseAvatar.clear(context);
            refreshArt();
        }
    }

    private void refreshArt() {
        if (DriveMediaService.active != null) {
            DriveMediaService.active.refreshAlbumArt();
        }
    }

    static Uri streamUri(Intent intent) {
        try {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) return (Uri) extra;
        } catch (Throwable ignored) {}
        try {
            ClipData clip = intent.getClipData();
            if (clip != null && clip.getItemCount() > 0) {
                Uri u = clip.getItemAt(0).getUri();
                if (u != null) return u;
            }
        } catch (Throwable ignored) {}
        try { return intent.getData(); } catch (Throwable ignored) { return null; }
    }
}
