# Security Policy

Android Linux Subsystem enforces a strict host-guest security boundary:

- Guest root privileges inside a VM never grant access to the Android host.
- Downloads are restricted to official HTTPS distribution mirrors with streaming SHA-256 verification.
- Archives are extracted using path-traversal-resistant checks (`SecurityUtils.resolveConfinedFile`).
- Host Android filesystems are never mounted into guests by default.
- Privileged permissions (`MANAGE_VIRTUAL_MACHINE`) are never bypassed or exploited.

Report suspected vulnerabilities privately to the repository maintainers before public disclosure.
