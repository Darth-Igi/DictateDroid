/*
 * AppThemeHelper.kt
 * Implements the AppThemeHelper object
 * An AppThemeHelper applies the selected app theme (light / dark / follow system), optional dynamic colors, and a themed context for the input view
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid.helpers

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import android.view.ContextThemeWrapper
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import io.github.darthigi.dictatedroid.Keys
import io.github.darthigi.dictatedroid.R


/*
 * AppThemeHelper object
 */
object AppThemeHelper {

    /* Define log tag */
    private val TAG: String = AppThemeHelper::class.java.simpleName


    /* Sets app theme */
    fun setTheme(nightModeState: String) {
        when (nightModeState) {
            Keys.STATE_THEME_DARK_MODE -> {
                if (AppCompatDelegate.getDefaultNightMode() != AppCompatDelegate.MODE_NIGHT_YES) {
                    // turn on dark mode
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                    Log.i(TAG, "Dark Mode activated.")
                }
            }
            Keys.STATE_THEME_LIGHT_MODE -> {
                if (AppCompatDelegate.getDefaultNightMode() != AppCompatDelegate.MODE_NIGHT_NO) {
                    // turn on light mode
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                    Log.i(TAG, "Theme: Light Mode activated.")
                }
            }
            Keys.STATE_THEME_FOLLOW_SYSTEM -> {
                if (AppCompatDelegate.getDefaultNightMode() != AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) {
                    // turn on mode "follow system"
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                    Log.i(TAG, "Theme: Follow System Mode activated.")
                }
            }
            else -> {
                // turn on mode "follow system"
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                Log.i(TAG, "Theme: Follow System Mode activated.")
            }
        }
    }


    /* Sets up Dynamic Colors based on user preferences */
    fun setupDynamicColors(application: Application) {
        val dynamicColorsEnabled = PreferencesHelper.loadDynamicColorsEnabled()
        val options = DynamicColorsOptions.Builder()
            .setOnAppliedCallback { activity ->
                if (!dynamicColorsEnabled) {
                    activity.setTheme(R.style.AppTheme)
                }
            }
            .setThemeOverlay(
                if (dynamicColorsEnabled) {
                    com.google.android.material.R.style.ThemeOverlay_Material3_DynamicColors_DayNight
                } else {
                    R.style.AppTheme
                }
            )
            .build()
        DynamicColors.applyToActivitiesIfAvailable(application, options)
    }


    /* Resolves the selected theme to a night-mode flag (UI_MODE_NIGHT_YES / _NO); "follow system" reads the context's current uiMode */
    fun resolveNightMode(context: Context): Int =
        when (PreferencesHelper.loadThemeSelection()) {
            Keys.STATE_THEME_LIGHT_MODE -> Configuration.UI_MODE_NIGHT_NO
            Keys.STATE_THEME_DARK_MODE -> Configuration.UI_MODE_NIGHT_YES
            else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        }


    /* Creates a themed context for the IME input view: applies the selected light / dark mode and, if enabled, dynamic colors */
    fun createInputViewContext(context: Context): Context {
        // resolve the selected theme to a night-mode flag; "follow system" keeps the context's current uiMode
        val nightMode: Int = resolveNightMode(context)
        // carry that night-mode into a config context — AppCompatDelegate's override does not reach an InputMethodService —
        // then apply the app's Material theme
        val configuration: Configuration = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        }
        var themedContext: Context = ContextThemeWrapper(context.createConfigurationContext(configuration), R.style.AppTheme)
        // apply Material You dynamic colors on top when the user enabled them (no-op below Android 12)
        if (PreferencesHelper.loadDynamicColorsEnabled()) {
            themedContext = DynamicColors.wrapContextIfAvailable(themedContext)
        }
        return themedContext
    }

}