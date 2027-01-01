package com.shakelab.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

public final class FamilyUpdateResult extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        int session = intent.getIntExtra(FamilyUpdates.EXTRA_SESSION, -1);
        if (status == PackageInstaller.STATUS_SUCCESS || session < 0) return;
        synchronized (FamilyUpdates.class) {
            String tag = intent.getStringExtra(FamilyUpdates.EXTRA_TAG);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION
                    && tag != null && FamilyUpdates.enabled(context)) {
                FamilyUpdates.requireConfirmation(context, tag);
            }
            // Never bring a confirmation screen over the game from a background job.
            FamilyUpdates.abandon(context.getPackageManager().getPackageInstaller(), session);
        }
    }
}
