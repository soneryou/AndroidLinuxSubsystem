// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import org.androidlinux.subsystem.AlsApplication
import org.androidlinux.subsystem.ui.AlsViewModel
import org.androidlinux.subsystem.ui.AndroidLinuxSubsystemApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as AlsApplication
        setContent {
            val vm: AlsViewModel = viewModel(
                factory = AlsViewModel.Factory(app, app.container),
            )
            AndroidLinuxSubsystemApp(viewModel = vm)
        }
    }
}
