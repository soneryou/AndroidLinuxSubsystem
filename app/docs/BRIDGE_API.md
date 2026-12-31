# Android Host API Bridge Specification

**Class:** `org.androidlinux.subsystem.bridges.AndroidApiBridges`  
**Filesystem Layout:** `org.androidlinux.subsystem.runtime.fs.FilesystemBridge`

All bridges run strictly within normal Android application permissions and preserve sandbox confinement.

---

## 1. Storage Bridge (SAF)

- **Host path:** `files/linux/shared/`
- **Guest bind mount (PRoot):** `/mnt/shared`
- **Mechanism:** Android Storage Access Framework (`ActivityResultContracts.OpenDocument`).
- **Security:** Filenames are sanitized (no path separators or `..` traversal) and resolved via `SecurityUtils.resolveConfinedFile`. Broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_*`) are **never** requested.

---

## 2. Network Bridge

- **Mechanism:** Uses the Android host OS TCP/UDP/DNS stack directly via `ConnectivityManager` transport probing (`Wi-Fi`, `Cellular`, `Ethernet`, `VPN`).
- **Guest DNS defaults:** `FilesystemBridge.ensureRootfsSkeleton()` creates default `etc/resolv.conf` and `etc/hosts` when absent.
- **Limitations:** `CAP_NET_ADMIN`, raw sockets, TUN/TAP, and `iptables` are blocked by the unprivileged Android sandbox.

---

## 3. Clipboard Bridge

- **Mechanism:** Android `ClipboardManager` (`readHostClipboardText()`, `writeHostClipboardText()`).
- **Privacy:** Plain-text operations are triggered explicitly by user action (or toggled off in **Settings**).

---

## 4. Audio Bridge

- **Playback:** Probes `AudioTrack.getMinBufferSize(48000, CHANNEL_OUT_STEREO, ENCODING_PCM_16BIT)`.
- **Capture:** Requires explicit opt-in runtime permission `Manifest.permission.RECORD_AUDIO` requested from **Settings**. Remains disabled when denied.

---

## 5. Notification & Lifecycle Bridge

- **Service:** `org.androidlinux.subsystem.core.runtime.VmForegroundService` (`foregroundServiceType="specialUse"`).
- **Notifications:** Opt-in bridge toggle in **Settings**; checks `Manifest.permission.POST_NOTIFICATIONS` on Android 13+ (API 33+).
- **WakeLock:** Acquires a bounded `PARTIAL_WAKE_LOCK` only during active downloads or running runtime sessions, released deterministically in `onDestroy()` / `ACTION_STOP`.
