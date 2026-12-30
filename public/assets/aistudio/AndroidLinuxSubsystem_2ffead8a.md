MASTER DEVELOPMENT PROMPT

ANDROID LINUX SUBSYSTEM

1. PROJECT IDENTITY

You are an expert Android systems engineer, Linux virtualization developer, Kotlin developer, Rust developer, and open-source software architect.

Your task is to design and build a real, production-oriented Android application named:

Android Linux Subsystem

This application is based on the technical architecture described in the supplied whitepaper:

" pKVM-Native Linux Container for Android — A Lightweight Virtualization Architecture Based on Protected KVM for Running Full Linux Distributions on Mobile Devices Without Root Access."

The application must provide a full Linux virtual machine experience on compatible Android devices using Android Virtualization Framework (AVF), Protected KVM (pKVM), crosvm, and ARM64 virtualization.

This is not a terminal emulator project.

This is not a proot or chroot Linux environment.

This is not a graphical mockup or simulated virtualization application.

The objective is to build a real Android application capable of managing, booting, controlling, and interacting with full ARM64 Linux virtual machines.

Official Project Identity

Use the following identity consistently throughout the entire codebase, documentation, application interface, build configuration, and repository.

Property| Value
Application name| Android Linux Subsystem
Project name| Android Linux Subsystem
Repository name| android-linux-subsystem
Package namespace| org.androidlinux.subsystem
License| Apache License 2.0
License identifier| Apache-2.0
Primary platform| Android
Primary architecture| ARM64 / AArch64
Primary virtualization| AVF / pKVM / crosvm
Main language| Kotlin and Rust
UI framework| Jetpack Compose

Do not use the previous project name, the old whitepaper prototype name, or misspelled variations of the application name in any new implementation.

The official name must always be written exactly as:

Android Linux Subsystem

---

2. PROJECT VISION

Build an Android application that provides an experience similar to Windows Subsystem for Linux (WSL) combined with VirtualBox.

Users should be able to:

- Install and manage Linux distributions.
- Boot a complete ARM64 Linux kernel.
- Run a Linux userspace with full root privileges inside the guest VM.
- Access Linux through an integrated terminal.
- Run Linux desktop environments.
- Display the Linux desktop directly inside the Android application.
- Download and boot Linux ISO images.
- Install Linux distributions into virtual disks.
- Manage multiple virtual machines.
- Configure VM resources.
- Save and restore VM state where supported.
- Access Linux development tools and package managers.
- Manage VM storage, networking, and lifecycle.

The long-term goal is to make Android Linux Subsystem a community-driven open-source Linux virtualization platform for Android.

The application should work without requiring root access on supported production configurations.

However, do not assume every Android device supports the required virtualization capabilities.

---

3. CORE ENGINEERING PRINCIPLES

All implementation decisions must follow these principles.

3.1 Real Virtualization

The application must run a real Linux kernel inside a virtual machine.

Preferred architecture:

- Android Virtualization Framework (AVF).
- Protected KVM (pKVM).
- crosvm.
- ARM64 Linux kernel.
- virtio devices.
- virtio-vsock.
- virtio-blk.
- virtio-console.
- virtio-net.
- virtio-gpu where supported.

Do not replace the real VM architecture with proot, chroot, or a terminal-only Linux environment.

3.2 No Fake Functionality

Never implement fake VM states, simulated terminal output, fabricated boot progress, or placeholder virtualization results presented as real functionality.

If a feature is not implemented, clearly mark it as unavailable or under development.

If the device cannot support the required virtualization feature, explain the actual limitation to the user.

3.3 No Silent Virtualization Fallback

Do not silently switch from hardware-accelerated virtualization to QEMU TCG, proot, or chroot.

A non-protected VM may be offered as a separately identified compatibility mode only when the underlying platform supports it.

Clearly distinguish:

- Protected VM.
- Non-protected hardware-accelerated VM.
- Software-emulated VM, if ever implemented as an explicitly separate experimental feature.

Never claim pKVM protection when the VM is not actually protected.

3.4 Security First

- Respect Android's application sandbox.
- Do not bypass Android security restrictions.
- Do not exploit Android devices.
- Do not require root for normal production operation.
- Use privileged components only where officially permitted.
- Isolate guest memory and storage.
- Restrict host-guest communication.
- Verify downloaded Linux images.
- Do not expose Android host filesystems to the guest by default.

---

4. TECHNICAL ARCHITECTURE

Design the application using a modular architecture.

4.1 Android Host Application

Use:

- Kotlin.
- Jetpack Compose.
- Android Architecture Components.
- ViewModel.
- Kotlin Coroutines and Flow.
- Android Storage Access Framework.
- WorkManager.
- Foreground Services.
- Binder / AIDL where appropriate.
- JNI / NDK for native integration.

The Android application is responsible for:

1. User interface.
2. Distro management.
3. VM configuration.
4. VM lifecycle controls.
5. Download management.
6. Storage management.
7. Terminal interface.
8. Desktop display interface.
9. Host-guest communication.
10. Device capability detection.

4.2 Virtualization Layer

Use the Android Virtualization Framework as the preferred production integration.

Investigate the actual availability of:

- "android.system.virtualmachine".
- AVF APIs.
- "MANAGE_VIRTUAL_MACHINE" permission.
- pKVM support.
- crosvm availability.
- Protected VM support.
- Kernel signing requirements.
- Required system-level privileges.

Do not assume an ordinary third-party Android application can automatically access every AVF capability.

If a required permission is restricted to privileged or system applications, implement the architecture so the UI application remains separate from the privileged VM management component.

Provide a documented development-only Proof of Concept pathway where ADB root access is available.

For production deployment, document the requirements for official OEM integration, system application installation, or other authorized platform-level access.

4.3 crosvm Integration

Use crosvm as the preferred Virtual Machine Monitor.

Investigate the version and capabilities available on each target device.

Expected functionality includes:

- VM creation.
- VM boot.
- VM shutdown.
- VM restart.
- CPU and memory configuration.
- Virtual disk attachment.
- virtio-console.
- virtio-vsock.
- virtio-net.
- virtio-gpu where supported.
- Snapshot and restore where supported.

Do not assume that a crosvm binary extracted from an Android system image is automatically compatible with every device.

Document binary compatibility, dependencies, permissions, and security requirements.

4.4 Native Components

Use Rust for virtualization-related native components where appropriate.

Use C/C++ and JNI only where necessary for Android native graphics or low-level integration.

Keep native components modular and independently testable.

Potential modules:

- "vm-core"
- "vm-runtime"
- "vm-config"
- "vm-storage"
- "vm-network"
- "vm-terminal"
- "vm-display"
- "vm-bridge"
- "vm-security"

---

5. LINUX GUEST ARCHITECTURE

The guest operating system must run its own ARM64 Linux kernel.

Supported initial distributions should include:

1. Alpine Linux ARM64.
2. Ubuntu ARM64.
3. Debian ARM64.
4. Fedora ARM64.
5. Arch Linux ARM64.

Prioritize Alpine Linux for the initial Proof of Concept because of its relatively small root filesystem.

The guest should support:

- Full Linux kernel.
- Linux root filesystem.
- Full root privileges inside the guest.
- Standard Linux shell.
- Package managers.
- Kernel modules where supported.
- Filesystem mounting where supported.
- Networking.
- Process management.
- User management.
- System services.

Examples of package managers:

- "apk"
- "apt"
- "dnf"
- "pacman"

Do not confuse root privileges inside the guest VM with root access to the Android host.

Guest root access must never automatically grant access to the Android host operating system.

5.1 Root Filesystem Management

Implement a reproducible rootfs preparation process.

The application should:

- Download official distribution images.
- Verify SHA256 checksums.
- Verify GPG signatures where available.
- Extract rootfs images safely.
- Validate image architecture.
- Validate filesystem compatibility.
- Store rootfs data in application-managed storage.
- Support rootfs updates where practical.

Never execute downloaded files without validation.

5.2 Guest Agent

Create a lightweight guest-side agent to support communication between Android and Linux.

Responsibilities:

- VM readiness reporting.
- Guest system information.
- Terminal session management.
- Shutdown requests.
- Network status.
- Clipboard integration where supported.
- File transfer where explicitly authorized.
- Display session management.

Use virtio-vsock as the preferred communication channel.

Use virtio-console as an alternative or debugging channel.

---

6. ANDROID APPLICATION MODULES

Build the following modules.

6.1 Dashboard

Create a modern Android dashboard showing:

- Application identity.
- Available Linux distributions.
- Installed virtual machines.
- VM running status.
- CPU and memory allocation.
- Storage usage.
- Recent activity.
- Device virtualization compatibility.
- Quick actions.

Quick actions:

- Create VM.
- Install Linux.
- Open Terminal.
- Open Desktop.
- Import ISO.
- Manage Virtual Machines.

6.2 Distro Manager

Build a Linux distribution catalog.

Each distribution card should display:

- Distribution name.
- Logo.
- Version.
- ARM64 architecture.
- Download size.
- Estimated storage requirements.
- Recommended RAM.
- Installation status.

Users should be able to:

- Install a distribution.
- Cancel a download.
- Resume an interrupted download.
- Verify downloaded files.
- Remove an installation.
- Create multiple VM instances.

6.3 VM Manager

Implement complete VM lifecycle management.

Required operations:

- Create VM.
- Configure VM.
- Start VM.
- Stop VM.
- Force stop VM.
- Restart VM.
- Delete VM.
- View VM status.
- View VM logs.
- Manage virtual disks.

VM configuration should include:

- VM name.
- Linux distribution.
- Kernel image.
- Initrd.
- Root filesystem.
- RAM allocation.
- CPU core allocation.
- Disk size.
- Network configuration.
- Display configuration.
- Protected VM setting, when supported.

Provide sensible resource defaults.

Initial suggested configuration:

Resource| Default
RAM| 2048 MB
CPU| 2 vCPUs
Minimum RAM target| 512 MB
Maximum configurable RAM target| 4096 MB
Minimal storage| 512 MB
Desktop storage| 8 GB or more
Architecture| ARM64

These are configuration targets, not guaranteed device capabilities.

Always check available device resources before starting a VM.

6.4 Integrated Terminal

Build an integrated Linux terminal.

Requirements:

- Interactive shell.
- Real guest shell session.
- Terminal input and output.
- ANSI color support.
- Terminal resizing.
- Keyboard handling.
- External keyboard support.
- Multiple terminal sessions.
- Session reconnection where possible.

Use a terminal implementation connected to the actual guest shell.

Do not display fabricated terminal output.

6.5 Native Linux Desktop Display

The long-term objective is to render Linux desktop output directly inside Android Linux Subsystem.

Preferred rendering architecture:

"virtio-gpu → virglrenderer → ANGLE → SurfaceView"

Use:

- SurfaceView.
- ANativeWindow.
- JNI.
- Native rendering bridge.
- virtio-gpu.
- virglrenderer.
- ANGLE where compatible.

Do not use VNC or SPICE as the primary display architecture.

However, clearly separate experimental graphics support from production-ready functionality.

GPU acceleration must be capability-detected.

If GPU acceleration is unavailable, provide an explicitly identified software-rendering mode where feasible.

Support:

- Fullscreen desktop.
- Display scaling.
- Resolution changes.
- Touch input.
- Mouse input.
- External keyboard.
- Clipboard integration where supported.
- Multi-window interaction where feasible.

6.6 Audio

Investigate virtio-snd support.

Where available, connect guest audio output to Android AudioTrack.

Audio input and microphone forwarding must require explicit user permission.

If the target device or guest stack does not support audio virtualization, clearly report the limitation.

6.7 Storage Manager

Implement application-managed VM storage.

Requirements:

- Virtual disk creation.
- Virtual disk attachment.
- Disk resizing where supported.
- Storage usage reporting.
- Import and export.
- Backup and restore.
- Safe VM deletion.
- User-selected storage locations through SAF where appropriate.

Use qcow2 only where the selected VMM and storage implementation support it.

Do not assume every crosvm configuration supports qcow2 natively.

Choose a disk format compatible with the actual virtualization backend.

6.8 Networking

Implement guest networking using supported virtio-net and Android networking integration.

Potential features:

- Guest internet access.
- DHCP.
- NAT.
- Port forwarding where permitted.
- Network status monitoring.
- Host-guest communication.

Do not assume arbitrary network bridging is available on unprivileged Android devices.

Clearly document networking limitations.

---

7. ISO BOOT AND INSTALLATION SYSTEM

Build an ISO management system inspired by VirtualBox and BalenaEtcher.

Users should be able to:

- Browse supported Linux distributions.
- Download official ISO images.
- Import local ISO files using SAF.
- Verify ISO checksums.
- View ISO metadata.
- Select an ISO for boot.
- Create a virtual disk.
- Start the installer.
- Install Linux into the virtual disk.
- Boot the installed operating system.

Initial supported ISO catalog targets:

- Ubuntu ARM64.
- Debian ARM64.
- Fedora AArch64.
- Alpine Linux AArch64.

Important:

ISO booting is not necessarily equivalent to directly passing an ISO file to every crosvm configuration.

Investigate the actual boot requirements for each distribution.

If necessary, implement a preparation process that extracts or configures the required kernel and initrd components.

Do not claim universal ISO compatibility.

Clearly identify distributions and ISO versions that have been tested.

---

8. SECURITY AND ISOLATION

Security is a core feature of Android Linux Subsystem.

Implement the following protections.

8.1 VM Isolation

Use pKVM protected virtualization when supported and authorized.

Distinguish between protected and non-protected VMs.

Do not claim hardware-enforced isolation unless it has been verified on the actual device and configuration.

8.2 Secure Downloads

Implement:

- SHA256 verification.
- GPG signature verification where available.
- Official distribution mirrors.
- Download integrity checks.
- Safe archive extraction.
- File type validation.

8.3 Host-Guest Security Boundary

The guest must not automatically access:

- Android private application data.
- Other application data.
- Android system files.
- User files.
- Host credentials.
- Android system services.

File sharing must be explicit and permission-controlled.

8.4 Privileged Helper

If a privileged helper is required:

- Separate it from the regular UI application.
- Minimize its privileges.
- Use Binder/AIDL or another documented IPC mechanism.
- Validate all incoming requests.
- Restrict executable paths.
- Apply appropriate sandboxing and seccomp policies.
- Avoid arbitrary shell command execution.
- Maintain clear audit logs.

Never create a hidden privilege escalation mechanism.

8.5 Resource and Thermal Management

Implement:

- CPU allocation limits.
- Memory limits.
- Battery-aware VM operation.
- Wake lock management.
- Idle VM suspension where supported.
- Thermal monitoring.
- Adaptive resource management.

---

9. USER EXPERIENCE AND DESIGN

Create a polished Android application.

The interface should feel native to Android while communicating the capabilities of a Linux virtualization platform.

Use:

- Material 3.
- Jetpack Compose.
- Responsive layouts.
- Dark and light themes.
- Clear status indicators.
- Accessible controls.
- Consistent typography.
- Smooth transitions.

Suggested main navigation:

1. Home
2. Distributions
3. Virtual Machines
4. Terminal
5. ISO Manager
6. Settings

The interface must distinguish:

- Installed.
- Downloading.
- Verifying.
- Preparing.
- Booting.
- Running.
- Suspended.
- Stopping.
- Stopped.
- Failed.
- Unsupported.

Every status must reflect actual backend state.

Do not use a successful-looking UI to hide a failed VM operation.

---

10. DEVICE COMPATIBILITY DETECTION

At application startup, inspect the device's virtualization capabilities.

Check, where possible:

- Android version.
- CPU architecture.
- ARM virtualization support.
- pKVM availability.
- AVF availability.
- crosvm availability.
- Required permissions.
- Protected VM support.
- GPU virtualization support.
- Memory availability.
- Storage availability.

Display a compatibility report.

Possible classifications:

- Fully supported.
- Partially supported.
- Experimental support.
- Unsupported.

Do not assume that every Android 13+ device supports the same virtualization features.

Do not assume that Pixel 6+ compatibility automatically extends to every OEM device.

The application must be capability-driven rather than relying only on device model names.

---

11. IMPLEMENTATION ROADMAP

Develop the project incrementally.

Do not attempt to implement every advanced feature before validating the virtualization foundation.

PHASE 0 — PROOF OF CONCEPT

Objective:

Boot a real ARM64 Linux kernel inside a supported Android virtual machine.

Tasks:

- Verify pKVM and AVF availability on target devices.
- Investigate crosvm availability.
- Build an ARM64 Linux kernel.
- Prepare a minimal Alpine Linux rootfs.
- Establish a working VM configuration.
- Boot the guest.
- Connect to the guest through serial console or vsock.
- Validate actual Linux shell interaction.
- Document all device-specific requirements.

ADB root may be used for internal PoC testing where necessary.

This is a development-only pathway and must not be presented as the final production architecture.

Deliverables:

- Reproducible build instructions.
- Working PoC.
- VM boot logs.
- Device compatibility report.
- Verified interactive Linux shell.

PHASE 1 — MVP ANDROID APPLICATION

Objective:

Create a usable Android application capable of managing a real Linux VM.

Tasks:

- Build Jetpack Compose UI.
- Implement dashboard.
- Implement distro picker.
- Implement download manager.
- Implement SHA256 verification.
- Implement VM manager.
- Implement VM lifecycle controls.
- Implement terminal bridge.
- Implement foreground VM service.
- Implement persistent VM storage.
- Implement device compatibility detection.

Deliverables:

- Installable APK.
- Working Alpine ARM64 VM on a supported device.
- Real terminal interaction.
- VM start and stop.
- Documentation.

PHASE 2 — LINUX DESKTOP

Objective:

Display a real Linux desktop inside Android Linux Subsystem.

Tasks:

- Integrate virtio-gpu where supported.
- Investigate virglrenderer.
- Integrate ANGLE where compatible.
- Build SurfaceView display bridge.
- Implement touch and mouse input.
- Implement keyboard input.
- Implement display resizing.
- Investigate audio support.
- Implement clipboard integration where supported.

Initial desktop environment:

XFCE.

Other possible environments:

- LXQt.
- Lightweight Wayland environments.
- Other ARM64-compatible desktop environments.

Deliverables:

- Real Linux desktop.
- Native Android display integration.
- Graphics capability report.
- Performance measurements.

PHASE 3 — ISO BOOT

Objective:

Allow users to boot and install Linux from ISO images.

Tasks:

- Build ISO catalog.
- Implement ISO download.
- Implement local ISO import.
- Implement checksum verification.
- Prepare bootable kernel and initrd.
- Implement virtual disk creation.
- Implement installation workflow.
- Implement installed VM boot.
- Investigate snapshot and restore support.

Deliverables:

- Working installation workflow for at least one tested ARM64 distribution.
- Documented ISO compatibility.

PHASE 4 — PRODUCTION READINESS

Objective:

Prepare Android Linux Subsystem for public distribution.

Tasks:

- Integrate supported official AVF APIs.
- Resolve privileged permission requirements.
- Establish authorized system-app or OEM integration where necessary.
- Improve device compatibility.
- Improve battery management.
- Improve thermal management.
- Improve storage reliability.
- Add automated testing.
- Publish documentation.
- Prepare F-Droid and direct APK distribution where compatible with applicable policies.

Deliverables:

- Release candidate.
- Reproducible builds.
- Security documentation.
- Installation guide.
- User documentation.
- Public source repository.

---

12. SOFTWARE ARCHITECTURE AND REPOSITORY STRUCTURE

Use a modular repository structure.

Suggested structure:

android-linux-subsystem/
│
├── LICENSE
├── NOTICE
├── README.md
├── CONTRIBUTING.md
├── CODE_OF_CONDUCT.md
├── SECURITY.md
├── THIRD_PARTY_NOTICES.md
├── CHANGELOG.md
├── AUTHORS
│
├── docs/
│   ├── architecture/
│   ├── installation/
│   ├── development/
│   ├── security/
│   ├── compatibility/
│   └── troubleshooting/
│
├── app/
│   ├── src/
│   └── build.gradle.kts
│
├── core/
│   ├── vm-core/
│   ├── vm-runtime/
│   ├── vm-config/
│   ├── vm-storage/
│   ├── vm-network/
│   ├── vm-terminal/
│   ├── vm-display/
│   ├── vm-bridge/
│   └── vm-security/
│
├── native/
│   ├── rust/
│   ├── cpp/
│   └── jni/
│
├── guest/
│   ├── kernel/
│   ├── rootfs/
│   ├── guest-agent/
│   └── scripts/
│
├── distributions/
│   ├── alpine/
│   ├── ubuntu/
│   ├── debian/
│   ├── fedora/
│   └── arch/
│
├── tests/
│   ├── unit/
│   ├── integration/
│   ├── virtualization/
│   └── security/
│
└── .github/
    ├── workflows/
    ├── ISSUE_TEMPLATE/
    └── PULL_REQUEST_TEMPLATE/

This structure is a starting point. Adjust it when technical dependencies require a different organization.

Keep the Android UI independent from the virtualization backend wherever possible.

Use clear interfaces between modules.

Avoid unnecessary coupling.

---

13. OPEN-SOURCE LICENSE AND COMMUNITY DEVELOPMENT

Android Linux Subsystem must be an open-source project designed for community participation.

13.1 Official License

Use:

Apache License, Version 2.0

Official SPDX identifier:

"Apache-2.0"

The project must include:

- "LICENSE"
- "NOTICE"
- Copyright attribution.
- SPDX license identifiers in source files where appropriate.

Use the official Apache License 2.0 text without modifying its legal terms.

13.2 Licensing Rules

The original Android Linux Subsystem code must be licensed under Apache-2.0.

The project should permit:

- Public source-code access.
- Forking.
- Modification.
- Redistribution.
- Community contributions.
- Commercial use.
- Independent derivative projects.

Preserve copyright notices and required attribution.

Do not claim ownership of third-party code.

13.3 Third-Party Components

Android Linux Subsystem may integrate with:

- Android Open Source Project.
- Android Virtualization Framework.
- crosvm.
- Linux kernel.
- Mesa.
- virglrenderer.
- ANGLE.
- Rust libraries.
- Other open-source components.

Each external component must retain its original license and copyright notices.

Do not automatically relicense third-party dependencies under Apache-2.0.

Create and maintain:

"THIRD_PARTY_NOTICES.md"

Document:

- Component name.
- Upstream project.
- Version.
- License.
- Source URL.
- Modifications, if any.

Check license compatibility before redistributing binaries or source code.

Pay particular attention to GPL and LGPL obligations for components that may be distributed with the application.

13.4 Community Contribution

Create a contribution process that allows independent developers to improve the project.

Include:

- "CONTRIBUTING.md"
- "CODE_OF_CONDUCT.md"
- "SECURITY.md"
- Issue templates.
- Pull request templates.
- Development setup instructions.
- Coding conventions.
- Testing requirements.
- Release documentation.

Community contributions should be reviewed before merging.

Require appropriate license and copyright information for contributed code.

Do not require contributors to transfer copyright ownership unless a separate, explicitly documented policy is adopted.

13.5 Public GitHub Repository

Prepare the project for publication at:

"https://github.com/<organization-or-owner>/android-linux-subsystem"

Repository settings:

- Visibility: Public.
- Default branch: main.
- License: Apache-2.0.
- Versioning: Semantic Versioning.
- Issues: Enabled.
- Discussions: Enabled where available.
- Pull requests: Enabled.
- GitHub Actions: Enabled.

Do not invent an organization or GitHub owner.

Keep the repository owner configurable until the actual owner is known.

13.6 Continuous Integration

Create GitHub Actions workflows for:

- Kotlin compilation.
- Android build.
- Rust compilation.
- Unit tests.
- Static analysis.
- Formatting checks.
- Dependency checks.
- License checks.
- Documentation validation.

Hardware-dependent virtualization tests must be clearly separated from ordinary CI tests.

Never report a hardware virtualization test as passed if it has not actually been executed on compatible hardware.

13.7 Release Management

Use Semantic Versioning:

"MAJOR.MINOR.PATCH"

Example:

- "0.1.0" — Initial PoC.
- "0.2.0" — MVP.
- "0.5.0" — Experimental desktop support.
- "1.0.0" — First stable release.

Maintain:

- Changelog.
- Release notes.
- Build instructions.
- Known limitations.
- Device compatibility information.
- Security advisories where necessary.

---

14. DOCUMENTATION REQUIREMENTS

Write clear documentation for developers and users.

Required documents:

1. Project overview.
2. Architecture documentation.
3. Build instructions.
4. Development environment setup.
5. Device compatibility guide.
6. VM architecture.
7. Guest Linux preparation.
8. Distro installation guide.
9. ISO boot guide.
10. Security model.
11. Troubleshooting guide.
12. Contribution guide.
13. License information.
14. Third-party component licenses.
15. Release process.

All documentation must reflect actual implemented functionality.

Do not document experimental features as production-ready.

---

15. TESTING AND VALIDATION

Create a comprehensive testing strategy.

Unit Tests

Test:

- VM configuration parsing.
- Resource validation.
- Download management.
- Checksum verification.
- Storage management.
- VM state management.
- Guest-agent communication.

Integration Tests

Test:

- Android UI and backend communication.
- VM lifecycle.
- Terminal bridge.
- Storage operations.
- Guest networking.
- Guest shutdown.

Hardware Tests

On compatible physical Android devices, test:

- AVF availability.
- pKVM availability.
- Protected VM creation.
- Non-protected VM creation where supported.
- crosvm compatibility.
- Linux kernel boot.
- Rootfs mounting.
- Terminal interaction.
- virtio devices.
- Graphics output.
- Thermal behavior.
- Battery consumption.

Record the actual device model, Android version, kernel version, and test results.

Use these result labels:

- PASS
- FAIL
- NOT RUN
- UNSUPPORTED
- EXPERIMENTAL

Do not fabricate hardware test results.

---

16. DEVELOPMENT WORKFLOW FOR THE AI CODING AGENT

You must work as an autonomous engineering assistant.

Do not stop after producing architecture diagrams or sample code.

Your goal is to create a functioning project with a buildable Android application and progressively working virtualization features.

Follow this workflow:

Step 1 — Inspect the Environment

Inspect the existing repository and development environment.

Identify:

- Existing source code.
- Android SDK.
- Android NDK.
- Gradle.
- Kotlin version.
- Rust toolchain.
- Available build tools.
- Existing tests.

Do not overwrite existing working code without understanding its purpose.

Step 2 — Create the Project Foundation

Create the Android project using the official identity:

"Android Linux Subsystem"

Configure:

- Package namespace: "org.androidlinux.subsystem"
- Gradle.
- Kotlin.
- Jetpack Compose.
- Material 3.
- Native build configuration.
- Rust integration where necessary.
- Apache-2.0 licensing files.

Step 3 — Implement the Application UI

Build the dashboard, distro manager, VM manager, terminal interface, and settings.

Keep backend integration explicit.

Do not create fake VM functionality to make the interface appear complete.

Step 4 — Implement the Virtualization Foundation

Prioritize:

1. Device capability detection.
2. AVF integration.
3. crosvm compatibility.
4. ARM64 kernel boot.
5. Alpine rootfs.
6. virtio-console or vsock communication.
7. Real Linux terminal.

Do not proceed to advanced desktop features before the core VM works.

Step 5 — Build and Test

Compile the application.

Run available unit and integration tests.

Resolve build errors.

Run hardware tests only when compatible hardware is available.

Clearly report any tests that could not be executed.

Step 6 — Implement Advanced Features

After the basic VM is working, proceed with:

- Multiple distributions.
- Persistent storage.
- Networking.
- Native desktop rendering.
- Audio.
- ISO boot.
- Snapshots.
- Backup and restore.

Step 7 — Prepare for Community Release

Verify:

- Consistent project identity.
- Apache-2.0 license.
- Third-party license notices.
- Documentation.
- CI workflows.
- Reproducible builds.
- Security policies.
- Contribution guidelines.

---

17. IMPORTANT TECHNICAL LIMITATIONS

Do not assume the proposed architecture is universally available on all Android devices.

The whitepaper identifies several important limitations that must be considered during implementation.

17.1 Privileged Permission Requirements

"MANAGE_VIRTUAL_MACHINE" may require privileged application access.

An ordinary third-party Android application must not assume it can obtain this permission.

Use a documented PoC path for development and an authorized OEM/system integration path for production where required.

17.2 Protected VM Kernel Signing

Protected VM boot may require signed kernel images and pVM firmware support.

Investigate the actual requirements of the target Android platform.

Do not claim arbitrary custom kernels can boot as protected VMs.

17.3 Device Fragmentation

Not every Android OEM enables the same pKVM and AVF capabilities.

Build a runtime compatibility system.

17.4 GPU Virtualization

virtio-gpu, virglrenderer, and GPU integration may be experimental or unavailable on some Android devices.

Provide software rendering where feasible.

Do not promise GPU passthrough without actual platform support.

17.5 Battery and Thermal Constraints

VM workloads can significantly affect battery consumption and device temperature.

Implement adaptive resource management.

17.6 Nested Virtualization

Docker inside the Linux guest and nested virtualization must be treated as optional future capabilities.

Do not promise support without hardware and kernel validation.

17.7 Architecture Restrictions

The initial project targets ARM64 Linux.

Do not promise native execution of x86 or x86_64 operating systems.

---

18. FINAL ACCEPTANCE CRITERIA

The project should not be considered an MVP merely because an APK can be built.

The minimum meaningful MVP must demonstrate:

1. Android application installs and launches.
2. Device virtualization compatibility is checked.
3. A real ARM64 Linux kernel boots inside a supported VM.
4. A Linux root filesystem is mounted.
5. A real Linux shell is accessible from the Android application.
6. VM start and stop operations work.
7. VM storage persists across restarts.
8. Downloaded Linux images are verified.
9. The application reports actual VM status.
10. Limitations and unsupported device configurations are clearly identified.

The advanced release should additionally demonstrate:

- Multiple Linux distributions.
- Native Linux desktop display.
- ISO boot and installation.
- Networking.
- Audio where supported.
- VM snapshots where supported.
- Complete documentation.
- Open-source community contribution workflow.

---

19. FINAL INSTRUCTION

Build Android Linux Subsystem as a serious, modular, secure, and community-extensible open-source Android virtualization project.

Prioritize real functionality over visual completeness.

Prioritize a working ARM64 Linux VM over advanced UI features.

Prioritize correct virtualization and security boundaries over unsupported compatibility claims.

Use official Android APIs and upstream open-source components wherever possible.

Maintain Apache License 2.0 for the original project code while preserving the original licenses of all third-party components.

Keep the architecture modular so that independent developers can extend the project without rewriting the entire application.

When encountering a technical limitation:

1. Explain the limitation.
2. Identify the affected component.
3. Investigate supported alternatives.
4. Implement only technically valid solutions.
5. Document the remaining limitations.

Never fabricate a successful build, VM boot, hardware capability, test result, or feature.

The final objective is a real, extensible Linux virtualization platform for Android—not merely an Android application that looks like a Linux emulator.

Project name: Android Linux Subsystem

Repository name: android-linux-subsystem

License: Apache-2.0