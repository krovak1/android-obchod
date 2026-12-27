package cz.marek.appforge;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Drží stahování naživu, i když se obchod schová. */
public class WorkService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int f, int id) {
        Notification n = Jobs.progress(this);
        if (Build.VERSION.SDK_INT >= 29) startForeground(Notes.PROGRESS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(Notes.PROGRESS, n);
        new Thread(() -> {
            Jobs.run(this);
            stopSelf(id);
        }, "instalace").start();
        return START_NOT_STICKY;
    }

    @Override public void onTimeout(int id, int type) { Jobs.cancelAll(); stopSelf(); }
}
