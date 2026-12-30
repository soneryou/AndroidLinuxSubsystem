# Changelog

All notable changes follow Semantic Versioning (`MAJOR.MINOR.PATCH`).

## [0.2.0] - 2026-12-30
### Added
- Official project identity (`Android Linux Subsystem`, `Apache-2.0`, `org.androidlinux.subsystem`).
- Real runtime capability detector (`AVF`, `pKVM`, `MANAGE_VIRTUAL_MACHINE`, `/dev/kvm`, `crosvm`, Vulkan/GLES, `AudioTrack`, battery, thermal).
- Room local persistence for VMs, ISOs, distro download states, runtime logs, and security audit trail.
- Official ARM64 distro catalog with OkHttp Range resume and upstream SHA-256 verification.
- Virtual disk manager creating real sparse raw `.img` files with expand-only resizing and SAF JSON export.
- SAF ISO9660 Primary Volume Descriptor & El Torito boot record inspector.
- Multi-session ANSI/VT100 terminal bridge with zero simulated shell output.
- `SurfaceView` native display host prepared for `virtio-gpu -> virglrenderer -> ANGLE`.
- Modular Rust workspace stubs (`native/rust/`) and GitHub Actions CI definition.
