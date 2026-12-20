package me.glor.fotorahmen;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import java.util.Calendar;

/** "sync": poll WebDAV. "wake": end of night, turn the screen back on. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if ("wake".equals(i.getAction())) {
            PowerManager.WakeLock wl = ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "fotorahmen:wake");
            wl.acquire(5000);
            c.startActivity(new Intent(c, FrameActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else {
            SyncService.start(c, false);
        }
    }

    /** Wake the screen at the next nightEnd. */
    static void scheduleWake(Context c) {
        Config cfg = new Config(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 2,
                new Intent(c, AlarmReceiver.class).setAction("wake"), PendingIntent.FLAG_UPDATE_CURRENT);
        int end = Config.minutes(cfg.nightEnd());
        if (end < 0 || Config.minutes(cfg.nightStart()) < 0) {
            am.cancel(pi);
            return;
        }
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, end / 60);
        t.set(Calendar.MINUTE, end % 60);
        t.set(Calendar.SECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_MONTH, 1);
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi);
    }
}
