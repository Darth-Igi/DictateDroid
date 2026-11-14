/*
 * DictateDroid.kt
 * Implements the DictateDroid class
 * DictateDroid is the base Application class of the app
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid

import android.app.Application
import android.util.Log
import io.github.darthigi.dictatedroid.helpers.AppThemeHelper
import io.github.darthigi.dictatedroid.helpers.CrashLogHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper.initPreferences


/*
 * DictateDroid class
 */
class DictateDroid: Application () {

    /* Define log tag */
    private val TAG: String = DictateDroid::class.java.simpleName


    /* Implements onCreate */
    override fun onCreate() {
        super.onCreate()
        // first of all: keep the last error readable from the settings (there is no adb on a test phone)
        CrashLogHelper.install(this)
        // ggml (in whisper.cpp and llama.cpp) would try to start gdb or lldb to print a backtrace on a fatal
        // error; this app never starts another program
        runCatching { android.system.Os.setenv("GGML_NO_BACKTRACE", "1", true) }
        Log.v(TAG, "DictateDroid application started.")
        initPreferences()

        // apply the selected app theme (light / dark / follow system)
        AppThemeHelper.setTheme(PreferencesHelper.loadThemeSelection())

        // apply Material You dynamic colors when the user enabled them
        AppThemeHelper.setupDynamicColors(this)
    }

}
