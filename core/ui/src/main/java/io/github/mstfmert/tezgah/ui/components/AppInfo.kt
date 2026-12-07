package io.github.mstfmert.tezgah.ui.components

import android.content.Context
import android.content.pm.ApplicationInfo

// Facts about the installed app, read from the app itself: a library module's own BuildConfig
// describes the library build, not the app the user installed.

/** True for development builds, where demo hints are shown. */
val Context.isDebuggableBuild: Boolean
    get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

/** The version name shown to the user, such as "1.2.0". */
val Context.appVersionName: String
    get() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
