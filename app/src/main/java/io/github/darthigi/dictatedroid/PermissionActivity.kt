/*
 * PermissionActivity.kt
 * Implements the PermissionActivity class
 * A PermissionActivity is a transparent trampoline that requests the RECORD_AUDIO permission for the IME
 *
 * This file is part of
 * VOXSCRIBE - Offline Voice-Input Keyboard for Android
 *
 * Copyright (c) 2026 - Y20K.org
 * Licensed under the MIT-License
 * http://opensource.org/licenses/MIT
 */


package io.github.darthigi.dictatedroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat


/*
 * PermissionActivity class
 */
class PermissionActivity: ComponentActivity() {

    /* Requests RECORD_AUDIO, then finishes; a permanent denial routes to the app's settings page */
    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // a denial with no rationale means "don't ask again": the system dialog no longer
            // appears, so the only way to grant is the app's own system settings page
            if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                openAppSettings()
            }
            finish()
        }


    /* Overrides onCreate from ComponentActivity */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // only fire on a fresh launch; a recreation redelivers the pending result to the launcher above
        if (savedInstanceState != null) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            finish()
        } else {
            requestPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }


    /* Opens this app's system settings page so a permanently-denied permission can still be granted */
    private fun openAppSettings() {
        val intent: Intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

}
