"""Verify the ZIP and ELF alignment of an ARM64 Android installation package."""

import argparse
import struct
import sys
import zipfile


PAGE_SIZE = 16384
ELF_HEADER = struct.Struct("<16sHHIQQQIHHHHHH")
PROGRAM_HEADER = struct.Struct("<II6Q")
ZIP_HEADER = struct.Struct("<4s5H3I2H")


def check_native_library(archive, raw, entry):
    with archive.open(entry) as library:
        ident, _, machine, _, _, programs, _, _, _, size, count, *_ = ELF_HEADER.unpack(
            library.read(ELF_HEADER.size)
        )
        if ident[:6] != b"\x7fELF\x02\x01" or machine != 183:
            raise ValueError(f"{entry.filename} is not AArch64 ELF")
        if size < PROGRAM_HEADER.size or programs + count * size > entry.file_size:
            raise ValueError(f"{entry.filename} has an invalid ELF program header table")
        load_count = 0
        for index in range(count):
            library.seek(programs + index * size)
            kind, _, offset, address, _, disk, memory, alignment = PROGRAM_HEADER.unpack(
                library.read(PROGRAM_HEADER.size)
            )
            if kind != 1:
                continue
            load_count += 1
            if alignment < PAGE_SIZE or alignment & (alignment - 1) or (address - offset) % alignment:
                raise ValueError(f"{entry.filename} has an ELF LOAD segment incompatible with 16 KiB pages")
            if disk > memory or offset + disk > entry.file_size:
                raise ValueError(f"{entry.filename} has an ELF LOAD segment outside the file")
        if not load_count:
            raise ValueError(f"{entry.filename} has no ELF LOAD segments")
    if entry.compress_type == zipfile.ZIP_STORED:
        raw.seek(entry.header_offset)
        header = ZIP_HEADER.unpack(raw.read(ZIP_HEADER.size))
        if header[0] != b"PK\x03\x04":
            raise ValueError(f"{entry.filename} has an invalid ZIP local header")
        data_offset = entry.header_offset + ZIP_HEADER.size + header[-2] + header[-1]
        if data_offset % PAGE_SIZE:
            raise ValueError(f"{entry.filename} starts at an unaligned ZIP offset {data_offset}")
    print(f"{entry.filename}: ARM64, 16 KiB alignment verified")


def check_apk(path):
    with open(path, "rb") as raw, zipfile.ZipFile(raw) as archive:
        names = archive.namelist()
        if len(set(names)) != len(names):
            raise ValueError("APK contains duplicate ZIP entries")
        if not {"AndroidManifest.xml", "classes.dex"}.issubset(names):
            raise ValueError("APK is missing its manifest or DEX")
        invalid = archive.testzip()
        if invalid:
            raise ValueError(f"APK CRC failed for {invalid}")
        libraries = [entry for entry in archive.infolist()
                     if entry.filename.startswith("lib/") and entry.filename.endswith(".so")]
        if not libraries or any(not entry.filename.startswith("lib/arm64-v8a/") for entry in libraries):
            raise ValueError("APK must contain only arm64-v8a native libraries")
        for library in libraries:
            check_native_library(archive, raw, library)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    args = parser.parse_args()
    try:
        check_apk(args.apk)
    except (OSError, ValueError, UnicodeError, zipfile.BadZipFile, struct.error) as error:
        sys.exit(f"APK verification failed: {error}")
