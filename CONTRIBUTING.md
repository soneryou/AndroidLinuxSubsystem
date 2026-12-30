# Contributing to Android Linux Subsystem

Thank you for contributing! All original contributions are licensed under **Apache License, Version 2.0** (`Apache-2.0`).

## Guidelines
- Never fabricate VM states, hardware test outcomes, checksums, or kernel boot logs.
- Keep virtualization backends cleanly decoupled behind `VmRuntimeBackend`.
- Include SPDX license headers in new source files.
- Never request broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_*`); use Android Storage Access Framework (SAF).
- Run `./gradlew :app:testDebugUnitTest` before opening a pull request.
- Hardware test reports must record device model, Android API, kernel version, and label results strictly as `PASS`, `FAIL`, `NOT RUN`, `UNSUPPORTED`, or `EXPERIMENTAL`.
