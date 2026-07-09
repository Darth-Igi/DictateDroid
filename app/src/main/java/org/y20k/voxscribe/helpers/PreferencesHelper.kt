/*
 * PreferencesHelper.kt
 * Implements the PreferencesHelper object
 * A PreferencesHelper provides helper methods for saving and loading values from shared preferences
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package org.y20k.voxscribe.helpers

import android.content.Context
import android.content.SharedPreferences
import org.y20k.voxscribe.Keys


/*
 * PreferencesHelper object
 */
object PreferencesHelper {

    /* The sharedPreferences object to be initialized */
    private lateinit var sharedPreferences: SharedPreferences

    /* Initialize a single sharedPreferences object when the app is launched */
    fun Context.initPreferences() {
        sharedPreferences = getSharedPreferences("$packageName${Keys.PREFERENCES_FILE_NAME_SUFFIX}", Context.MODE_PRIVATE)
    }

}
