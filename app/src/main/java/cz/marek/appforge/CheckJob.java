package cz.marek.appforge;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Build;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Pravidelná kontrola na pozadí, na přání i tichá aktualizace přes Wi-Fi. */
public class CheckJob extends JobService {
    private static final int ID = 7;

    /** hours = 0 kontrolu vypne. */
    static void plan(Context c, boolean again) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        long h;
        try { h = Long.parseLong(Store.set("hours", "6")); } catch (NumberFormatException e) { h = 6; }
        if (h <= 0) { s.cancel(ID); return; }
        if (!again && s.getPendingJob(ID) != null) return;
        s.schedule(new JobInfo.Builder(ID, new ComponentName(c, CheckJob.class)).setPeriodic(h * Core.HOUR)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            try {
                Store.refresh(false);
                if (Build.VERSION.SDK_INT >= 31 && Store.on("auto", false) && !getSystemService(ConnectivityManager.class).isActiveNetworkMetered()) {
                    List<String> ids = new ArrayList<>();
                    for (JSONObject a : Store.updates()) if (a.optBoolean("ours")) ids.add(a.optString("id"));
                    if (!ids.isEmpty()) { Jobs.add(ids, true); Jobs.run(this); }
                }
                Notes.report(this);
            } finally { jobFinished(p, false); }
        }, "kontrola").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { Jobs.cancelSilent(); return false; }
}
