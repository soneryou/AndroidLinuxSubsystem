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
        assertTrue(caps.checks.any { it.id == "qemu_tcg" })
        assertTrue(caps.avfState.label.isNotBlank())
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

    @Test
    fun `room migration 1 to 2 preserves existing alpine VM config and artifacts`() {
        val dbFile = ApplicationProvider.getApplicationContext<Context>().getDatabasePath("migration_test.db")
        if (dbFile.exists()) dbFile.delete()
        val sqlite = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS virtual_machines (
                id TEXT NOT NULL PRIMARY KEY,
                name TEXT NOT NULL,
                distroId TEXT NOT NULL,
                distroName TEXT NOT NULL,
                virtualizationMode TEXT NOT NULL,
                status TEXT NOT NULL,
                ramMb INTEGER NOT NULL,
                cpuCores INTEGER NOT NULL,
                diskSizeGb INTEGER NOT NULL,
                diskPath TEXT NOT NULL,
                diskFormat TEXT NOT NULL,
                kernelPath TEXT,
                initrdPath TEXT,
                rootfsPath TEXT,
                isoId TEXT,
                networkMode TEXT NOT NULL,
                displayMode TEXT NOT NULL,
                displayResolution TEXT NOT NULL,
                audioEnabled INTEGER NOT NULL,
                clipboardEnabled INTEGER NOT NULL,
                protectedVmRequested INTEGER NOT NULL,
                guestAgentVsockPort INTEGER NOT NULL,
                createdAtMillis INTEGER NOT NULL,
                updatedAtMillis INTEGER NOT NULL,
                lastError TEXT,
                lastStatusDetail TEXT
            )
            """.trimIndent(),
        )
        sqlite.execSQL(
            """
            INSERT INTO virtual_machines VALUES (
                'vm_existing', 'Alpine Existing', 'alpine-arm64', 'Alpine Linux',
                'PROTECTED_PKVM', 'STOPPED', 2048, 2, 2,
                '/data/user/0/com.aistudio.linuxsubsystem.alskvm/files/vms/vm_existing/disk.img',
                'RAW_SPARSE', NULL, NULL,
                '/data/user/0/com.aistudio.linuxsubsystem.alskvm/files/distros/alpine-arm64.tar.gz',
                NULL, 'VIRTIO_NET_NAT', 'HEADLESS', '1280x720', 0, 1, 1, 1024, 100, 100, NULL, NULL
            )
            """.trimIndent(),
        )
        sqlite.version = 1
        sqlite.close()

        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(
            ApplicationProvider.getApplicationContext(),
        )
            .name(dbFile.absolutePath)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                override fun onUpgrade(
                    db: androidx.sqlite.db.SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) {
                    org.androidlinux.subsystem.core.data.AlsDatabase.MIGRATION_1_2.migrate(db)
                }
            })
            .build()

        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(config)
        val migratedDb = helper.writableDatabase
        migratedDb.query("SELECT * FROM virtual_machines WHERE id = 'vm_existing'").use { cursor ->
            assertTrue("Existing VM row must be preserved across v1->v2 migration", cursor.moveToFirst())
            assertEquals(2048, cursor.getInt(cursor.getColumnIndexOrThrow("ramMb")))
            assertEquals(2, cursor.getInt(cursor.getColumnIndexOrThrow("cpuCores")))
            assertEquals("HEADLESS", cursor.getString(cursor.getColumnIndexOrThrow("displayMode")))
            assertEquals("VIRTIO_NET_NAT", cursor.getString(cursor.getColumnIndexOrThrow("networkMode")))
            assertTrue(cursor.getString(cursor.getColumnIndexOrThrow("diskPath")).endsWith("disk.img"))
            assertTrue(cursor.getString(cursor.getColumnIndexOrThrow("rootfsPath")).endsWith("alpine-arm64.tar.gz"))
            assertEquals("AVF", cursor.getString(cursor.getColumnIndexOrThrow("backendType")))
            assertEquals("NOT_INSTALLED", cursor.getString(cursor.getColumnIndexOrThrow("kernelStatus")))
            assertEquals("ARCHIVE_ONLY", cursor.getString(cursor.getColumnIndexOrThrow("rootfsStatus")))
        }
        helper.close()
        dbFile.delete()
    }

    @Test
    fun `compatibility engine reports avf independence and syscall matrix`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fsBridge = org.androidlinux.subsystem.runtime.fs.FilesystemBridge(context.filesDir)
        val report = org.androidlinux.subsystem.runtime.compat.CompatibilityEngine(context, fsBridge).inspect()

        val avfCheck = report.checks.firstOrNull { it.id == "avf_independence" }
        assertTrue("Expected avf_independence check", avfCheck != null)
        assertEquals("PASS", avfCheck?.status)
        assertTrue(report.hostKernel.isSharedAndroidKernel)
        assertTrue(report.hostKernel.osVersion.isNotBlank())
        assertTrue(report.syscallMatrix.size >= 6)
        assertTrue(report.checks.any { it.id == "proot_backend" })
    }
}
