// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

//! Core VM configuration validation and lifecycle types for Android Linux Subsystem.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum VirtualizationMode {
    ProtectedPkvm,
    NonProtectedHw,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct VmSpec {
    pub id: String,
    pub ram_mb: u32,
    pub vcpus: u32,
    pub disk_size_gb: u32,
    pub mode: VirtualizationMode,
    pub vsock_cid: u32,
}

impl VmSpec {
    pub fn validate(&self) -> Result<(), &'static str> {
        if self.id.is_empty() || !self.id.chars().all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-') {
            return Err("Invalid VM identifier");
        }
        if !(512..=4096).contains(&self.ram_mb) {
            return Err("RAM must be between 512 MB and 4096 MB");
        }
        if self.vcpus == 0 || self.vcpus > 16 {
            return Err("vCPU count must be between 1 and 16");
        }
        if !(1..=64).contains(&self.disk_size_gb) {
            return Err("Disk size must be between 1 GB and 64 GB");
        }
        if self.vsock_cid < 3 {
            return Err("vsock CID must be >= 3");
        }
        Ok(())
    }
}
