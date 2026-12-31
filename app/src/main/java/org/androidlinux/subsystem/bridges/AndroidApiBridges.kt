// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.bridges

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import org.androidlinux.subsystem.core.security.SecurityUtils
import org.androidlinux.subsystem.runtime.fs.FilesystemBridge
import org.androidlinux.subsystem.runtime.model.BridgeStatus
import java.io.File
import java.io.FileOutputStream

/**
 * Modular Android-to-Linux Host API Bridge.
 *
 * Bridges host services (Storage via SAF, Network state, Clipboard, Audio,
 * opt-in Notifications, Lifecycle) into Linux userspace environments while
 * strictly obeying Android permissions and sandbox boundaries.
 */
class AndroidApiBridges(
    private val context: Context,
    private val fsBridge: FilesystemBridge,
) {

    fun inspectStatus(notificationsEnabledPref: Boolean): BridgeStatus {
        val (online, transport) = queryNetworkState()
        val audioOut = runCatching {
            val min = AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            min > 0 && AudioAttributes.USAGE_MEDIA >= 0
        }.getOrDefault(false)
        val audioInGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val notifPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return BridgeStatus(
            storageReady = fsBridge.sharedRoot.exists() && fsBridge.sharedRoot.canWrite(),
            networkOnline = online,
            networkTransport = transport,
            dnsAvailable = online,
            clipboardReady = context.getSystemService(ClipboardManager::class.java) != null,
            audioOutputReady = audioOut,
            audioInputGranted = audioInGranted,
            notificationsEnabled = notificationsEnabledPref,
            notificationPermissionGranted = notifPerm,
            foregroundServiceReady = true,
        )
    }

    /** Storage Bridge: Copies a user-selected SAF file into app-confined `files/linux/shared/`. */
    fun importFileToShared(uri: Uri): Result<File> = runCatching {
        var displayName = "imported_file"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
            }
        }
        val safeName = displayName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "shared_file" }
            .take(80)
        val target = SecurityUtils.resolveConfinedFile(fsBridge.sharedRoot, safeName)
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Unable to open selected document stream.")
        input.use { src ->
            FileOutputStream(target).use { dst ->
                src.copyTo(dst, bufferSize = 32 * 1024)
                dst.flush()
            }
        }
        target
    }

    /** Clipboard Bridge: Reads plain text from Android clipboard for Linux guest paste. */
    fun readHostClipboardText(): String? {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()
    }

    /** Clipboard Bridge: Writes plain text from Linux guest into Android clipboard. */
    fun writeHostClipboardText(label: String, text: String): Boolean {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        return true
    }

    /** Network Bridge: Reports real Android host network transport & notes NET_ADMIN restriction. */
    fun queryNetworkState(): Pair<Boolean, String> = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false to "Unavailable"
        val net = cm.activeNetwork ?: return false to "Offline"
        val caps = cm.getNetworkCapabilities(net) ?: return false to "Offline"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> true to "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> true to "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> true to "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> true to "VPN"
            else -> caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) to "Connected"
        }
    }.getOrDefault(false to "Unknown")
}
