"""Verify the Seed 13 kernel container offline. Never write an image or device."""

import hashlib
import struct
from compression import zstd
from pathlib import Path


EXPECTED = "12524ce25054c52a9a124484051de54742f0763a97bc3b68c81d25ea6e70e680"
CHUNKS = Path(__file__).resolve().parents[2] / "backup" / "chunks"
MIB = 1024 * 1024


def rockchip_crc(payload):
    # Rockchip CRC_32 uses 0x04c10db7, unlike the usual CRC-32 polynomial.
    table = []
    for n in range(256):
        value = n << 24
        for _ in range(8):
            feedback = 0x04C10DB7 if value >> 31 else 0
            value = ((value << 1) ^ feedback) & 0xFFFFFFFF
        table.append(value)
    crc = 0
    for byte in payload:
        crc = ((crc << 8) & 0xFFFFFFFF) ^ table[(crc >> 24) ^ byte]
    return crc


def main():
    with zstd.open(CHUNKS / "0000.zst") as first:
        first.seek(36 * MIB)
        stock = first.read(28 * MIB)
    with zstd.open(CHUNKS / "0001.zst") as second:
        stock += second.read(4 * MIB)
    if hashlib.sha256(stock).hexdigest() != EXPECTED:
        raise SystemExit("Backup differs from the verified RockUSB readback")
    magic, size = struct.unpack_from("<4sI", stock)
    payload = stock[8:8 + size]
    if magic != b"KRNL" or payload[56:60] != b"ARM\x64":
        raise SystemExit("Unexpected container or ARM64 header")
    crc = rockchip_crc(payload)
    rebuilt = struct.pack("<4sI", b"KRNL", len(payload)) + payload + struct.pack("<I", crc)
    if rebuilt.ljust(32 * MIB, b"\0") != stock:
        raise SystemExit("Repacked image differs from stock")
    print(f"Stock container matches: {size} payload bytes, CRC {crc:08x}, SHA-256 {EXPECTED}")


if __name__ == "__main__":
    main()
