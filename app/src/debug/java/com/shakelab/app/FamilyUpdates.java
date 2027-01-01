package com.shakelab.app;

import android.app.Activity;
import android.content.Context;

/** Debug installs have no updater components or network/install permissions. */
final class FamilyUpdates {
    static final int CREDENTIAL_REQUEST = 7431;

    private FamilyUpdates() {}

    static boolean supported(Context context) { return false; }
    static boolean enabled(Context context) { return false; }
    static boolean schedule(Context context) { return false; }
    static void authenticate(Activity activity) {}
    static void showSettings(Activity activity) {}
}
