//! Imports a rootfs tar.gz into the inode store (the android/setup map).
//!
//! The whole import is done in one transaction, keeping permission bits (setuid included),
//! owners, mtimes, symlinks and hardlinks. Paths are resolved only in the store's namespace, so
//! `..`, absolute paths and symlinks pointing outside in the tar never touch the host filesystem
//! (§12 item 3).

use std::io::{self, Read, Seek};

use flate2::read::GzDecoder;
use zip::ZipArchive;

use crate::errno::Errno;
use crate::vfs::store::{Ino, ROOT, Store, mode};

const TERMUX_UID: u32 = 1000;
const TERMUX_GID: u32 = 1000;
const TERMUX_PREFIX: &[&[u8]] = &[b"data", b"data", b"com.termux", b"files", b"usr"];
const TERMUX_ROOT_LINKS: &[(&[u8], &[u8])] = &[
    (b"bin", b"/data/data/com.termux/files/usr/bin"),
    (b"etc", b"/data/data/com.termux/files/usr/etc"),
    (b"home", b"/data/data/com.termux/files/home"),
    (b"lib", b"/data/data/com.termux/files/usr/lib"),
    (b"lib64", b"/data/data/com.termux/files/usr/lib"),
    (b"sbin", b"/data/data/com.termux/files/usr/bin"),
    (b"tmp", b"/data/data/com.termux/files/usr/tmp"),
    (b"usr", b"/data/data/com.termux/files/usr"),
    (b"var", b"/data/data/com.termux/files/usr/var"),
];
/// Import statistics.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct ImportReport {
    /// Number of directories.
    pub dirs: u64,
    /// Number of regular files.
    pub files: u64,
    /// Number of symlinks.
    pub symlinks: u64,
    /// Number of hardlinks.
    pub hardlinks: u64,
    /// Number of device nodes and FIFOs.
    pub nodes: u64,
}

/// Imports from a gzip-compressed tar stream.
pub fn import_tar_gz(store: &Store, reader: impl Read) -> Result<ImportReport, Errno> {
    store.transaction(|store| {
        let mut archive = tar::Archive::new(GzDecoder::new(reader));
        let mut report = ImportReport::default();
        // Directory mtimes are set last: creating entries in a directory later would set its mtime
        // to now (GNU tar does the same)
        let mut dir_times = Vec::new();
        let entries = archive.entries().map_err(tar_err)?;
        for entry in entries {
            let mut entry = entry.map_err(tar_err)?;
            let path = entry.path_bytes().into_owned();
            let comps = components(&path)?;
            let header = entry.header();
            let perm = header.mode().map_err(tar_err)? & 0o7777;
            let uid = header.uid().map_err(tar_err)? as u32;
            let gid = header.gid().map_err(tar_err)? as u32;
            let mtime_ns = header.mtime().map_err(tar_err)? as i64 * 1_000_000_000;
            let kind = header.entry_type();
            let Some((name, parents)) = comps.split_last() else {
                // The root directory in the tar: only update its attributes
                store.set_owner_mode(ROOT, perm, uid, gid)?;
                dir_times.push((ROOT, mtime_ns));
                continue;
            };
            let parent = ensure_dir(store, parents, &mut report)?;
            let existing = store.lookup(parent, name)?;

            let ino = if kind.is_dir() {
                let ino = match existing {
                    Some(ino) => ino,
                    None => {
                        report.dirs += 1;
                        store.mkdir(parent, name, perm, uid, gid)?
                    }
                };
                store.set_owner_mode(ino, perm, uid, gid)?;
                dir_times.push((ino, mtime_ns));
                continue;
            } else if existing.is_some() {
                return Err(Errno::EEXIST);
            } else if kind.is_file() {
                report.files += 1;
                let (ino, mut file) = store.create_file(parent, name, perm, uid, gid)?;
                io::copy(&mut entry, &mut file).map_err(tar_err)?;
                ino
            } else if kind.is_symlink() {
                report.symlinks += 1;
                let target = entry.link_name_bytes().ok_or(Errno::EINVAL)?.into_owned();
                store.symlink(parent, name, &target, uid, gid)?
            } else if kind.is_hard_link() {
                report.hardlinks += 1;
                let target = entry.link_name_bytes().ok_or(Errno::EINVAL)?.into_owned();
                let target_comps = components(&target)?;
                let mut ino = ROOT;
                for c in &target_comps {
                    ino = store.lookup(ino, c)?.ok_or(Errno::ENOENT)?;
                }
                store.link(parent, name, ino)?;
                continue;
            } else if kind.is_character_special() || kind.is_block_special() || kind.is_fifo() {
                report.nodes += 1;
                let ty = if kind.is_character_special() {
                    mode::S_IFCHR
                } else if kind.is_block_special() {
                    mode::S_IFBLK
                } else {
                    mode::S_IFIFO
                };
                let major = header.device_major().ok().flatten().unwrap_or(0) as u64;
                let minor = header.device_minor().ok().flatten().unwrap_or(0) as u64;
                let rdev = (major << 8 & 0xfff00) | (minor & 0xff) | (minor << 12 & !0xfffff);
                store.mknod(parent, name, ty | perm, rdev, uid, gid)?
            } else {
                continue; // metadata entries such as pax headers
            };
            store.set_mtime(ino, mtime_ns)?;
        }
        for (ino, mtime_ns) in dir_times {
            store.set_mtime(ino, mtime_ns)?;
        }
        Ok(report)
    })
}

/// Imports the official Termux bootstrap ZIP beneath its fixed guest prefix.
///
/// ZIP names and the symlink manifest are interpreted only in the store. The app verifies the
/// archive's pinned size and digest before calling this importer.
pub fn import_termux_zip(store: &Store, reader: impl Read + Seek) -> Result<ImportReport, Errno> {
    store.transaction(|store| {
        let mut archive = ZipArchive::new(reader).map_err(zip_err)?;
        let mut report = ImportReport::default();
        let mut symlinks = None;

        ensure_dir_as(store, TERMUX_PREFIX, &mut report, TERMUX_UID, TERMUX_GID)?;
        for index in 0..archive.len() {
            let mut entry = archive.by_index(index).map_err(zip_err)?;
            let raw_path = entry.name_raw().to_vec();
            if raw_path == b"SYMLINKS.txt" {
                if symlinks.is_some() {
                    return Err(Errno::EEXIST);
                }
                let mut data = Vec::new();
                entry.read_to_end(&mut data).map_err(zip_io_err)?;
                symlinks = Some(data);
                continue;
            }

            let components = zip_components(&raw_path)?;
            if components.is_empty() {
                if entry.is_dir() {
                    continue;
                }
                return Err(Errno::EINVAL);
            }
            if entry.is_symlink() {
                return Err(Errno::EINVAL);
            }
            let mut path = Vec::with_capacity(TERMUX_PREFIX.len() + components.len());
            path.extend_from_slice(TERMUX_PREFIX);
            path.extend(components);
            let (name, parents) = path.split_last().ok_or(Errno::EINVAL)?;
            let parent = ensure_dir_as(store, parents, &mut report, TERMUX_UID, TERMUX_GID)?;
            let perm = entry
                .unix_mode()
                .unwrap_or(if entry.is_dir() { 0o755 } else { 0o644 })
                & 0o7777;

            if entry.is_dir() {
                let ino = match store.lookup(parent, name)? {
                    Some(ino) if store.kind(ino)? == mode::S_IFDIR => ino,
                    Some(_) => return Err(Errno::EEXIST),
                    None => {
                        report.dirs += 1;
                        store.mkdir(parent, name, perm, TERMUX_UID, TERMUX_GID)?
                    }
                };
                store.set_owner_mode(ino, perm, TERMUX_UID, TERMUX_GID)?;
            } else if entry.is_file() {
                if store.lookup(parent, name)?.is_some() {
                    return Err(Errno::EEXIST);
                }
                report.files += 1;
                let (_, mut file) =
                    store.create_file(parent, name, perm, TERMUX_UID, TERMUX_GID)?;
                io::copy(&mut entry, &mut file).map_err(zip_io_err)?;
            } else {
                return Err(Errno::EINVAL);
            }
        }

        let manifest = symlinks.ok_or(Errno::EINVAL)?;
        import_termux_symlinks(store, &manifest, &mut report)?;

        for path in [
            &[&b"data"[..], b"data", b"com.termux", b"files"][..],
            &[&b"data"[..], b"data", b"com.termux", b"files", b"home"][..],
            &[
                &b"data"[..],
                b"data",
                b"com.termux",
                b"cache",
                b"apt",
                b"archives",
            ][..],
            &[
                &b"data"[..],
                b"data",
                b"com.termux",
                b"files",
                b"usr",
                b"local",
                b"bin",
            ][..],
            &[
                &b"data"[..],
                b"data",
                b"com.termux",
                b"files",
                b"usr",
                b"local",
                b"libexec",
            ][..],
        ] {
            ensure_dir_as(store, path, &mut report, TERMUX_UID, TERMUX_GID)?;
        }
        let home = ensure_dir_as(
            store,
            &[b"data", b"data", b"com.termux", b"files", b"home"],
            &mut report,
            TERMUX_UID,
            TERMUX_GID,
        )?;
        store.set_owner_mode(home, 0o700, TERMUX_UID, TERMUX_GID)?;
        if store.lookup(ROOT, b"root")?.is_none() {
            store.mkdir(ROOT, b"root", 0o700, 0, 0)?;
            report.dirs += 1;
        }
        for &(name, target) in TERMUX_ROOT_LINKS {
            if store.lookup(ROOT, name)?.is_some() {
                return Err(Errno::EEXIST);
            }
            store.symlink(ROOT, name, target, 0, 0)?;
            report.symlinks += 1;
        }
        Ok(report)
    })
}

fn tar_err(e: io::Error) -> Errno {
    crate::debug::log(format_args!("rootfs import: {e}"));
    Errno::EIO
}

/// Splits a path into components, dropping empty components, `.` and the leading `/`; EINVAL on
/// `..`.
fn components(path: &[u8]) -> Result<Vec<&[u8]>, Errno> {
    let mut out = Vec::new();
    for c in path.split(|&b| b == b'/') {
        match c {
            b"" | b"." => {}
            b".." => return Err(Errno::EINVAL),
            c => out.push(c),
        }
    }
    Ok(out)
}

/// Finds (creating it if needed) the directory for a path, without following symlinks.
fn ensure_dir(store: &Store, comps: &[&[u8]], report: &mut ImportReport) -> Result<Ino, Errno> {
    let mut dir = ROOT;
    for c in comps {
        dir = match store.lookup(dir, c)? {
            Some(ino) => ino,
            None => {
                report.dirs += 1;
                store.mkdir(dir, c, 0o755, 0, 0)?
            }
        };
    }
    Ok(dir)
}
/// Splits a ZIP path without permitting it to escape the imported prefix.
fn zip_components(path: &[u8]) -> Result<Vec<&[u8]>, Errno> {
    if path.is_empty() || path[0] == b'/' || path.contains(&0) {
        return Err(Errno::EINVAL);
    }
    let mut out = Vec::new();
    for component in path.split(|&b| b == b'/') {
        match component {
            b"" | b"." => {}
            b".." => return Err(Errno::EINVAL),
            component => out.push(component),
        }
    }
    Ok(out)
}

fn ensure_dir_as(
    store: &Store,
    comps: &[&[u8]],
    report: &mut ImportReport,
    uid: u32,
    gid: u32,
) -> Result<Ino, Errno> {
    let mut dir = ROOT;
    for component in comps {
        dir = match store.lookup(dir, component)? {
            Some(ino) if store.kind(ino)? == mode::S_IFDIR => ino,
            Some(_) => return Err(Errno::ENOTDIR),
            None => {
                report.dirs += 1;
                store.mkdir(dir, component, 0o755, uid, gid)?
            }
        };
    }
    Ok(dir)
}

fn import_termux_symlinks(
    store: &Store,
    manifest: &[u8],
    report: &mut ImportReport,
) -> Result<(), Errno> {
    let manifest = std::str::from_utf8(manifest).map_err(|_| Errno::EINVAL)?;
    for line in manifest.lines().filter(|line| !line.is_empty()) {
        let (target, path) = line.split_once('←').ok_or(Errno::EINVAL)?;
        if target.is_empty() || target.contains('\0') {
            return Err(Errno::EINVAL);
        }
        let path = path.strip_prefix("./").unwrap_or(path);
        let path = zip_components(path.as_bytes())?;
        let (name, parents) = path.split_last().ok_or(Errno::EINVAL)?;
        let mut path_with_prefix = Vec::with_capacity(TERMUX_PREFIX.len() + parents.len());
        path_with_prefix.extend_from_slice(TERMUX_PREFIX);
        path_with_prefix.extend_from_slice(parents);
        let parent = ensure_dir_as(store, &path_with_prefix, report, TERMUX_UID, TERMUX_GID)?;
        if store.lookup(parent, name)?.is_some() {
            return Err(Errno::EEXIST);
        }
        store.symlink(parent, name, target.as_bytes(), TERMUX_UID, TERMUX_GID)?;
        report.symlinks += 1;
    }
    Ok(())
}

fn zip_err(error: zip::result::ZipError) -> Errno {
    crate::debug::log(format_args!("Termux bootstrap import: {error}"));
    Errno::EIO
}

fn zip_io_err(error: io::Error) -> Errno {
    crate::debug::log(format_args!("Termux bootstrap import: {error}"));
    Errno::EIO
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tar_gz(build: impl FnOnce(&mut tar::Builder<Vec<u8>>)) -> Vec<u8> {
        let mut builder = tar::Builder::new(Vec::new());
        build(&mut builder);
        let raw = builder.into_inner().unwrap();
        let mut gz = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::fast());
        std::io::Write::write_all(&mut gz, &raw).unwrap();
        gz.finish().unwrap()
    }

    fn header(kind: tar::EntryType, mode: u32, size: u64) -> tar::Header {
        let mut h = tar::Header::new_gnu();
        h.set_entry_type(kind);
        h.set_mode(mode);
        h.set_size(size);
        h.set_mtime(1_700_000_000);
        h.set_uid(0);
        h.set_gid(0);
        h
    }

    #[test]
    fn imports_files_links_and_modes() {
        let data = tar_gz(|b| {
            b.append_data(
                &mut header(tar::EntryType::Directory, 0o755, 0),
                "./bin/",
                &[][..],
            )
            .unwrap();
            b.append_data(
                &mut header(tar::EntryType::Regular, 0o4755, 5),
                "./bin/busybox",
                &b"hello"[..],
            )
            .unwrap();
            let mut l = header(tar::EntryType::Symlink, 0o777, 0);
            b.append_link(&mut l, "./bin/ls", "/bin/busybox").unwrap();
            let mut h = header(tar::EntryType::Link, 0o755, 0);
            b.append_link(&mut h, "./sbin/bb", "./bin/busybox").unwrap();
        });
        let dir = std::env::temp_dir().join(format!("tuxport-import-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let store = Store::create(&dir).unwrap();
        let report = import_tar_gz(&store, &data[..]).unwrap();
        assert_eq!((report.files, report.symlinks, report.hardlinks), (1, 1, 1));

        let bin = store.lookup(ROOT, b"bin").unwrap().unwrap();
        let busybox = store.lookup(bin, b"busybox").unwrap().unwrap();
        let st = store.stat(busybox).unwrap();
        assert_eq!((st.mode, st.size, st.nlink), (mode::S_IFREG | 0o4755, 5, 2));
        assert_eq!(st.mtime_ns, 1_700_000_000 * 1_000_000_000);
        // The directory's mtime is the one from the tar, not the time entries were created in it
        assert_eq!(
            store.stat(bin).unwrap().mtime_ns,
            1_700_000_000 * 1_000_000_000
        );
        let ls = store.lookup(bin, b"ls").unwrap().unwrap();
        assert_eq!(store.readlink(ls).unwrap(), b"/bin/busybox");
        let sbin = store.lookup(ROOT, b"sbin").unwrap().unwrap();
        assert_eq!(store.lookup(sbin, b"bb").unwrap(), Some(busybox));
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn rejects_parent_components() {
        assert_eq!(components(b"./a/../b"), Err(Errno::EINVAL));
        assert_eq!(components(b"/a//b/.").unwrap(), vec![&b"a"[..], &b"b"[..]]);
    }
    #[test]
    fn imports_termux_zip_prefix_and_symlinks() {
        use std::io::{Cursor, Write};

        let mut archive = zip::ZipWriter::new(Cursor::new(Vec::new()));
        let dir_options = zip::write::SimpleFileOptions::default().unix_permissions(0o755);
        let file_options = zip::write::SimpleFileOptions::default()
            .compression_method(zip::CompressionMethod::Deflated)
            .unix_permissions(0o755);
        archive.add_directory("bin/", dir_options).unwrap();
        archive.start_file("bin/tool", file_options).unwrap();
        archive.write_all(b"tool payload").unwrap();
        archive
            .start_file("SYMLINKS.txt", zip::write::SimpleFileOptions::default())
            .unwrap();
        archive
            .write_all("tool←./bin/tool-link\n".as_bytes())
            .unwrap();
        let bytes = archive.finish().unwrap().into_inner();

        let dir =
            std::env::temp_dir().join(format!("tuxport-termux-import-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let store = Store::create(&dir).unwrap();
        let report = import_termux_zip(&store, Cursor::new(bytes)).unwrap();
        assert_eq!(report.files, 1);
        assert_eq!(report.symlinks, TERMUX_ROOT_LINKS.len() as u64 + 1);

        let path = b"/data/data/com.termux/files/usr/bin/tool";
        assert_eq!(
            crate::vfs::read_file(&store, path).unwrap(),
            b"tool payload"
        );
        let mut dir_ino = ROOT;
        for component in [
            b"data".as_slice(),
            b"data",
            b"com.termux",
            b"files",
            b"usr",
            b"bin",
        ] {
            dir_ino = store.lookup(dir_ino, component).unwrap().unwrap();
        }
        let tool = store.lookup(dir_ino, b"tool").unwrap().unwrap();
        assert_eq!(store.stat(tool).unwrap().mode, mode::S_IFREG | 0o755);
        let link = store.lookup(dir_ino, b"tool-link").unwrap().unwrap();
        assert_eq!(store.readlink(link).unwrap(), b"tool");
        let usr = store.lookup(ROOT, b"usr").unwrap().unwrap();
        assert_eq!(
            store.readlink(usr).unwrap(),
            b"/data/data/com.termux/files/usr"
        );
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn rejects_unsafe_zip_paths() {
        for path in [
            &b"/etc/passwd"[..],
            &b"../escape"[..],
            &b"bin/../../escape"[..],
            &b"bin\0tool"[..],
        ] {
            assert_eq!(zip_components(path), Err(Errno::EINVAL));
        }
        assert_eq!(
            zip_components(b"./bin/pkg").unwrap(),
            vec![&b"bin"[..], &b"pkg"[..]]
        );
    }

    #[test]
    fn resolver_setup_leaves_symlinked_etc_alone() {
        let dir =
            std::env::temp_dir().join(format!("tuxport-termux-resolv-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let store = Store::create(&dir).unwrap();
        let etc = store
            .symlink(ROOT, b"etc", b"/data/data/com.termux/files/usr/etc", 0, 0)
            .unwrap();
        super::super::ensure_resolv_conf(&store).unwrap();
        assert_eq!(store.lookup(ROOT, b"etc").unwrap(), Some(etc));
        assert_eq!(store.kind(etc).unwrap(), mode::S_IFLNK);
        let _ = std::fs::remove_dir_all(&dir);
    }
}
