use std::fs::File;
use std::io::{Read, Write};

use zeroize::Zeroizing;

use crate::models::VetraError;

/// Hard upper bound for a single streaming attachment (100 MiB).
pub const MAX_ATTACHMENT_BYTES: usize = 100 * 1024 * 1024;
const STREAM_CHUNK_BYTES: usize = 64 * 1024;

/// Safely duplicates a caller-owned raw POSIX file descriptor (`F_DUPFD_CLOEXEC`)
/// without taking ownership of the caller's FD — preventing double-close and FD leaks.
#[cfg(unix)]
fn dup_raw_fd_to_file(raw_fd: i32) -> Result<File, VetraError> {
    use std::os::fd::BorrowedFd;
    if raw_fd < 0 {
        return Err(VetraError::IoFailure("negative raw file descriptor".to_owned()));
    }
    // SAFETY: Caller guarantees `raw_fd` is a valid open file descriptor for the duration
    // of this synchronous FFI call (Kotlin `ParcelFileDescriptor.use { it.fd }`).
    // `try_clone_to_owned()` duplicates the FD via `F_DUPFD_CLOEXEC`, so closing the returned
    // `File` never closes the caller's original FD.
    let borrowed = unsafe { BorrowedFd::borrow_raw(raw_fd) };
    let owned = borrowed
        .try_clone_to_owned()
        .map_err(|e| VetraError::IoFailure(format!("failed to dup raw_fd: {e}")))?;
    Ok(File::from(owned))
}

#[cfg(not(unix))]
fn dup_raw_fd_to_file(_raw_fd: i32) -> Result<File, VetraError> {
    Err(VetraError::IoFailure(
        "raw_fd streaming is only supported on Unix/Android".to_owned(),
    ))
}

/// Streams all bytes from `source_raw_fd` into a `Zeroizing<Vec<u8>>` buffer outside any lock.
/// Never calls `seek()` or `metadata().len()` (safe for pipes and SAF FDs) and enforces
/// `MAX_ATTACHMENT_BYTES`.
pub fn stream_read_from_raw_fd(source_raw_fd: i32) -> Result<Zeroizing<Vec<u8>>, VetraError> {
    let mut file = dup_raw_fd_to_file(source_raw_fd)?;
    let mut out = Zeroizing::new(Vec::new());
    let mut chunk = Zeroizing::new(vec![0u8; STREAM_CHUNK_BYTES]);

    loop {
        let n = file
            .read(&mut chunk)
            .map_err(|e| VetraError::IoFailure(format!("read from attachment fd failed: {e}")))?;
        if n == 0 {
            break;
        }
        let next_len = out
            .len()
            .checked_add(n)
            .ok_or(VetraError::AttachmentTooLarge)?;
        if next_len > MAX_ATTACHMENT_BYTES {
            return Err(VetraError::AttachmentTooLarge);
        }
        out.extend_from_slice(&chunk[..n]);
    }
    Ok(out)
}

/// Streams `data` in 64 KiB chunks to `target_raw_fd` outside any lock.
/// Never calls `seek()` or `metadata().len()` (safe for pipes, memfd, and SAF FDs).
pub fn stream_write_to_raw_fd(target_raw_fd: i32, data: &[u8]) -> Result<(), VetraError> {
    let mut file = dup_raw_fd_to_file(target_raw_fd)?;
    for chunk in data.chunks(STREAM_CHUNK_BYTES) {
        file.write_all(chunk)
            .map_err(|e| VetraError::IoFailure(format!("write to attachment fd failed: {e}")))?;
    }
    file.flush()
        .map_err(|e| VetraError::IoFailure(format!("flush attachment fd failed: {e}")))?;
    Ok(())
}
