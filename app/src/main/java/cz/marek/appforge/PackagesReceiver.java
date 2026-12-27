package cz.marek.appforge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Po aktualizaci samotného obchodu se znovu naplánuje kontrola (udělá to App při startu procesu). */
public class PackagesReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) CheckJob.plan(c, true);
    }
}
