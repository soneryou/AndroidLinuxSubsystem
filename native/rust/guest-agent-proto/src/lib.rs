// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

//! Host-guest virtio-vsock control frame definitions.

pub const DEFAULT_VSOCK_PORT: u32 = 1024;
pub const PROTOCOL_VERSION: u16 = 1;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MessageType {
    Ready,
    SystemInfo,
    TerminalResize { cols: u16, rows: u16 },
    ShutdownRequest,
    NetworkStatus,
    ClipboardSync,
}
