"""Build the offline RK808 experiment. Never opens a device or overwrites a file."""
import hashlib
import runpy
import struct
import sys
from pathlib import Path

stock = runpy.run_path(str(Path(__file__).with_name("check-stock.py")))
crc = stock["rockchip_crc"]
if len(sys.argv) not in (2, 3) or (len(sys.argv) == 3 and sys.argv[2] != "--v2"):
    raise SystemExit("Usage: build-experiment.py FOLDER [--v2]")
folder = Path(sys.argv[1])
v2 = len(sys.argv) == 3
original = (folder / "stock-kernel.img").read_bytes()
if hashlib.sha256(original).hexdigest() != stock["EXPECTED"]:
    raise SystemExit("Wrong source image")
size = struct.unpack_from("<I", original, 4)[0]
end = 8 + size
image = bytearray(original)
if crc(original[8:end]) != struct.unpack_from("<I", original, end)[0]:
    raise SystemExit("Stock CRC mismatch")

# Payload-relative addresses. Keep periodic interrupts disabled, but leave
# the RTC alarm mask and enable bits untouched. No app-specific gating.
for offset, before, after in (
    (0x4CDAF8, 0x52800C02, 0x52800802),  # mov w2, #96 -> #64 (also copied to w3)
    (0x4CDB14, 0x52800182, 0x52800082),  # mov w2, #12 -> #4
):
    if struct.unpack_from("<I", original, 8 + offset)[0] != before:
        raise SystemExit("Unexpected ARM64 instruction")
    struct.pack_into("<I", image, 8 + offset, after)
expected = [0x4CDB01, 0x4CDB1D]
if v2:
    # rk808_shutdown: w2 is both mask and value for register 0x4b.
    # DEV_OFF (bit 0) instead of DEV_OFF_RST (bit 3).
    pos = 8 + 0x4CD360
    if struct.unpack_from("<5I", original, pos) != (
        0x52800102, 0x52800961, 0x910003FD, 0x2A0203E3, 0x97FFC035
    ):
        raise SystemExit("Unexpected shutdown sequence")
    struct.pack_into("<I", image, pos, 0x52800022)
    expected[:0] = [pos, pos + 1]
struct.pack_into("<I", image, end, crc(image[8:end]))
changed = [n for n, (a, b) in enumerate(zip(original, image)) if a != b]
if [n for n in changed if n < end] != expected or image[end+4:] != original[end+4:]:
    raise SystemExit("Unexpected change outside the masks or CRC")
for n in changed:
    print(f"{n:08x}: {original[n]:02x} -> {image[n]:02x}")
print(hashlib.sha256(image).hexdigest())
name = "rtc-experimental-v2.img" if v2 else "rtc-experimental.img"
with (folder / name).open("xb") as output:
    output.write(image)
