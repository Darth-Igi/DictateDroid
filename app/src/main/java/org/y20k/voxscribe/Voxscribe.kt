/*
 * Voxscribe.kt
 * Implements the Voxscribe class
 * Voxscribe is the base Application class of the app
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package org.y20k.voxscribe

import android.app.Application
import android.util.Log
import org.y20k.voxscribe.helpers.AppThemeHelper
import org.y20k.voxscribe.helpers.PreferencesHelper
import org.y20k.voxscribe.helpers.PreferencesHelper.initPreferences


/*
 * Voxscribe class
 */
class Voxscribe: Application () {

    /* Define log tag */
    private val TAG: String = Voxscribe::class.java.simpleName


    /* Implements onCreate */
    override fun onCreate() {
        super.onCreate()
        Log.v(TAG, "Voxscribe application started.")
        initPreferences()

        // apply the selected app theme (light / dark / follow system)
        AppThemeHelper.setTheme(PreferencesHelper.loadThemeSelection())

        // apply Material You dynamic colors when the user enabled them
        AppThemeHelper.setupDynamicColors(this)
    }

}
