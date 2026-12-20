package me.glor.fotorahmen;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Boot and self-update: start the frame and the sync loop. */
public class SystemReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        SyncService.start(c, false);
        c.startActivity(new Intent(c, FrameActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
