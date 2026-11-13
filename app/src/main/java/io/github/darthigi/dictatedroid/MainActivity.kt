/*
 * MainActivity.kt
 * Implements the MainActivity class
 * A MainActivity is the app's entry screen and hosts the settings fragment
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.darthigi.dictatedroid.helpers.AppThemeHelper
import io.github.darthigi.dictatedroid.helpers.PreferencesHelper


/*
 * MainActivity class
 */
class MainActivity: AppCompatActivity (), SharedPreferences.OnSharedPreferenceChangeListener {

    /* Overrides onCreate from AppCompatActivity */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        // apply system bar insets so the toolbar and list are not drawn under the bars
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    /* Overrides onResume from AppCompatActivity */
    override fun onResume() {
        super.onResume()
        // start watching for changes in shared preferences
        PreferencesHelper.registerPreferenceChangeListener(this)
    }

    /* Overrides onPause from AppCompatActivity */
    override fun onPause() {
        super.onPause()
        // stop watching for changes in shared preferences
        PreferencesHelper.unregisterPreferenceChangeListener(this)
    }

    /* Overrides onSharedPreferenceChanged from OnSharedPreferenceChangeListener */
    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            Keys.PREF_THEME_SELECTION -> {
                AppThemeHelper.setTheme(PreferencesHelper.loadThemeSelection())
            }
        }
    }

}
