// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.R
import org.androidlinux.subsystem.core.capability.DeviceCapabilityDetector
import org.androidlinux.subsystem.core.storage.VirtualDiskManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlsRobolectricTest {

    @Test
    fun `app identity matches Android Linux Subsystem`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Android Linux Subsystem", context.getString(R.string.app_name))
    }

    @Test
    fun `capability detector returns non-empty honest probe report`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val caps = DeviceCapabilityDetector(context).inspect()
        assertTrue(caps.checks.isNotEmpty())
        assertTrue(caps.checks.any { it.id == "avf_api" })
        assertTrue(caps.checks.any { it.id == "manage_vm_perm" })
        assertTrue(caps.summary.isNotBlank())
    }

    @Test
    fun `virtual disk manager creates and cleans up sparse disk image`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        org.robolectric.shadows.ShadowStatFs.registerStats(
            context.filesDir.absolutePath,
            100_000,
            50_000,
            50_000,
        )
        val dm = VirtualDiskManager(context)
        val created = dm.createVirtualDisk("vm_unit_test", 1)
        assertTrue("Expected disk creation to succeed: ${created.exceptionOrNull()?.message}", created.isSuccess)
        val file = created.getOrThrow()
        assertTrue(file.exists())
        assertEquals(1024L * 1024L * 1024L, file.length())
        assertTrue(dm.deleteVmStorage("vm_unit_test"))
        assertTrue(!file.exists())
    }
}
