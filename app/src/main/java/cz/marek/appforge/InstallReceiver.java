package cz.marek.appforge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

public class InstallReceiver extends BroadcastReceiver {
    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context c, Intent i) {
        Jobs.answer(c, i.getStringExtra("job"), i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1), i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
                i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), i.getParcelableExtra(Intent.EXTRA_INTENT));
    }
}
