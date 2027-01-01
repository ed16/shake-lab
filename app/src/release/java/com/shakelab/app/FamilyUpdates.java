package com.shakelab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import java.util.concurrent.TimeUnit;

final class FamilyUpdates {
    static final String PACKAGE = "com.shakelab.family.ed16";
    static final String SIGNER =
            "1f59737205b83bd7706771260f71474c6d68eb1366afd44750076c768b11e059";
    static final String EXTRA_TAG = "update.tag";
    static final String EXTRA_SESSION = "update.session";
    static final int CREDENTIAL_REQUEST = 7431;
    private static final int JOB_ID = 7432;

    private FamilyUpdates() {}

    static boolean supported(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && PACKAGE.equals(context.getPackageName());
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("family-updates", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return supported(context) && settings(context).getBoolean("enabled", false);
    }

    static String confirmationTag(Context context) {
        return settings(context).getString("confirmation-tag", "");
    }

    static void requireConfirmation(Context context, String tag) {
        settings(context).edit().putString("confirmation-tag", tag).apply();
    }

    static boolean schedule(Context context) {
        if (!enabled(context)) return false;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB_ID) != null) return true;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, FamilyUpdateJob.class))
                .setPeriodic(TimeUnit.DAYS.toMillis(1))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setRequiresStorageNotLow(true)
                .setPersisted(true)
                .build();
        try {
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
        } catch (IllegalStateException | SecurityException error) {
            return false;
        }
    }

    @SuppressWarnings("deprecation") // Framework screen-lock UI, without a biometric dependency.
    static void authenticate(Activity activity) {
        if (!supported(activity)) return;
        KeyguardManager keyguard = activity.getSystemService(KeyguardManager.class);
        Intent confirm = keyguard.createConfirmDeviceCredentialIntent(
                activity.getString(R.string.family_updates_title),
                activity.getString(R.string.family_updates_credential));
        if (confirm == null) {
            Toast.makeText(activity, R.string.family_updates_lock_needed, Toast.LENGTH_LONG).show();
        } else {
            activity.startActivityForResult(confirm, CREDENTIAL_REQUEST);
        }
    }

    static void showSettings(Activity activity) {
        if (!supported(activity)) return;
        boolean active = enabled(activity);
        boolean allowed = activity.getPackageManager().canRequestPackageInstalls();
        String message = activity.getString(active
                ? R.string.family_updates_enabled : R.string.family_updates_disabled);
        if (!allowed) {
            message += "\n\n" + activity.getString(R.string.family_updates_permission);
        } else if (active && !confirmationTag(activity).isEmpty()) {
            message += "\n\n" + activity.getString(R.string.family_updates_manual);
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.family_updates_title)
                .setMessage(message)
                .setNegativeButton(android.R.string.cancel, null);
        if (!allowed && active) {
            dialog.setNeutralButton(R.string.family_updates_system_settings,
                    (unused, which) -> openInstallPermission(activity));
        }
        dialog.setPositiveButton(active ? R.string.family_updates_disable : R.string.family_updates_enable,
                (unused, which) -> {
                    if (active) {
                        disable(activity);
                    } else {
                        settings(activity).edit().putBoolean("enabled", true).apply();
                        if (!schedule(activity)) {
                            disable(activity);
                            Toast.makeText(activity, R.string.family_updates_error, Toast.LENGTH_LONG).show();
                        } else if (!allowed) {
                            openInstallPermission(activity);
                        }
                    }
                }).show();
    }

    private static void openInstallPermission(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.fromParts("package", activity.getPackageName(), null)));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(activity, R.string.family_updates_settings_error, Toast.LENGTH_LONG).show();
        }
    }

    private static void disable(Context context) {
        synchronized (FamilyUpdates.class) {
            settings(context).edit().clear().apply();
            context.getSystemService(JobScheduler.class).cancel(JOB_ID);
            PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            for (PackageInstaller.SessionInfo session : installer.getMySessions()) {
                abandon(installer, session.getSessionId());
            }
        }
    }

    static void abandon(PackageInstaller installer, int sessionId) {
        try {
            installer.abandonSession(sessionId);
        } catch (IllegalStateException | SecurityException ignored) {
            // The session has already been finalized or removed.
        }
    }
}
