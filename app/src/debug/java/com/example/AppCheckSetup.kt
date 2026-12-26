package com.example

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Debug builds use the App Check debug provider. On first run it prints a debug token to Logcat;
 * add that token in the Firebase console (App Check > Apps > Manage debug tokens).
 */
object AppCheckSetup {
    const val PROVIDER = "debug"

    fun install() {
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
    }
}
