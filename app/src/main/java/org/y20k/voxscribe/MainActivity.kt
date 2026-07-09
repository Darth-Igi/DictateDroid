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


package org.y20k.voxscribe

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat


/*
 * MainActivity class
 */
class MainActivity: AppCompatActivity () {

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

}
