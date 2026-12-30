// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem

import android.app.Application
import org.androidlinux.subsystem.core.capability.DeviceCapabilityDetector
import org.androidlinux.subsystem.core.data.AlsDatabase
import org.androidlinux.subsystem.core.data.AlsRepository
import org.androidlinux.subsystem.core.network.ImageDownloadManager
import org.androidlinux.subsystem.core.runtime.VmForegroundService
import org.androidlinux.subsystem.core.runtime.VmRuntimeCoordinator
import org.androidlinux.subsystem.core.storage.VirtualDiskManager

/** Manual dependency container avoiding annotation-processing DI overhead. */
class AppContainer(application: Application) {
    val capabilityDetector = DeviceCapabilityDetector(application)
    val diskManager = VirtualDiskManager(application)
    val downloadManager = ImageDownloadManager(diskManager.distrosRoot)
    val database = AlsDatabase.getInstance(application)
    val repository = AlsRepository(application, database, diskManager, downloadManager)
    val runtimeCoordinator = VmRuntimeCoordinator()
}

class AlsApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        VmForegroundService.ensureChannels(this)
    }
}
