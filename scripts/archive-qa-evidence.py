#!/usr/bin/env python3
"""Archive explicitly selected private QA evidence and verify it without extracting it."""
import argparse
import hashlib
import os
from tempfile import NamedTemporaryFile
from pathlib import Path, PurePosixPath
import zipfile


def digest(stream):
    checksum = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b''):
        checksum.update(block)
    return checksum.hexdigest()


def member(name):
    path = PurePosixPath(name)
    if not path.parts or path.is_absolute() or '..' in path.parts or str(path) != name or '\\' in name or ':' in name:
        raise ValueError(f'Unsafe archive member {name!r}')
    return name


def verify(archive):
    with zipfile.ZipFile(archive) as files:
        expected = {}
        for line in files.read('SHA256SUMS.txt').decode().splitlines():
            checksum, name = line.split('  ', 1)
            name = member(name)
            if name in expected:
                raise ValueError(f'Duplicate checksum for {name}')
            expected[name] = checksum
        names = files.namelist()
        if len(names) != len(set(names)) or set(names) != set(expected) | {'SHA256SUMS.txt'}:
            raise ValueError('Archive and checksum index disagree')
        for name, checksum in expected.items():
            with files.open(name) as stream:
                if digest(stream) != checksum:
                    raise ValueError(f'Checksum mismatch for {name}')
    with archive.open('rb') as stream:
        print(f'{len(expected)} entries verified; {archive.stat().st_size} bytes; SHA-256 {digest(stream)}')


def create(root, selection, archive):
    root = root.resolve(strict=True)
    names = selection.read_text().splitlines()
    if not names or len(names) != len(set(names)) or 'SHA256SUMS.txt' in names:
        raise ValueError('Expected a nonempty unique file list')
    # The caller reviews each relative path. Never recursively collect a directory.
    paths = {}
    for name in sorted(names):
        path = root / member(name)
        if path.resolve(strict=True) != path or not path.is_file():
            raise ValueError(f'Expected a regular evidence file inside the selected root: {name}')
        paths[name] = path
    with NamedTemporaryFile(dir=archive.parent) as raw:
        checksums = []
        with zipfile.ZipFile(raw, 'w', zipfile.ZIP_DEFLATED, compresslevel=2) as files:
            for name, path in paths.items():
                with path.open('rb') as stream:
                    checksums.append(f'{digest(stream)}  {name}\n')
                files.write(path, name)
            files.writestr('SHA256SUMS.txt', ''.join(checksums))
        raw.flush()
        os.fsync(raw.fileno())
        verify(Path(raw.name))
        # Publish only the verified inode and never overwrite a previous archive.
        os.link(raw.name, archive)



if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest='command', required=True)
    pack = commands.add_parser('create')
    pack.add_argument('root', type=Path)
    pack.add_argument('selection', type=Path)
    pack.add_argument('archive', type=Path)
    check = commands.add_parser('verify')
    check.add_argument('archive', type=Path)
    args = parser.parse_args()
    if args.command == 'verify':
        verify(args.archive)
    else:
        create(args.root, args.selection, args.archive)
