"""Hitta ljus ring/pixel i ett område av en PNG utan PIL: pngbox.py fil.png x0 y0 x1 y1 [tröskel]"""
import struct
import sys
import zlib

path = sys.argv[1]
x0, y0, x1, y1 = (int(v) for v in sys.argv[2:6])
thr = int(sys.argv[6]) if len(sys.argv) > 6 else 140

data = open(path, "rb").read()
pos = 8
idat = b""
w = h = bd = ct = None
while pos < len(data):
    ln, typ = struct.unpack(">I4s", data[pos:pos + 8])
    body = data[pos + 8:pos + 8 + ln]
    if typ == b"IHDR":
        w, h, bd, ct = struct.unpack(">IIBB", body[:10])
    elif typ == b"IDAT":
        idat += body
    elif typ == b"IEND":
        break
    pos += 12 + ln

channels = {0: 1, 2: 3, 4: 2, 6: 4}[ct]
bpp = channels * (bd // 8)
raw = zlib.decompress(idat)
stride = w * bpp
prev = bytearray(stride)
minx = miny = 10 ** 9
maxx = maxy = -1


def paeth(a, b, c):
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    return b if pb <= pc else c


off = 0
for y in range(h):
    f = raw[off]
    off += 1
    line = bytearray(raw[off:off + stride])
    off += stride
    if f == 1:
        for i in range(bpp, stride):
            line[i] = (line[i] + line[i - bpp]) & 0xFF
    elif f == 2:
        for i in range(stride):
            line[i] = (line[i] + prev[i]) & 0xFF
    elif f == 3:
        for i in range(stride):
            a = line[i - bpp] if i >= bpp else 0
            line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
    elif f == 4:
        for i in range(stride):
            a = line[i - bpp] if i >= bpp else 0
            c = prev[i - bpp] if i >= bpp else 0
            line[i] = (line[i] + paeth(a, prev[i], c)) & 0xFF
    if y0 <= y <= y1:
        for x in range(max(x0, 0), min(x1, w - 1) + 1):
            i = x * bpp
            lum = (line[i] + line[i + 1] + line[i + 2]) // 3
            if lum >= thr:
                minx, maxx = min(minx, x), max(maxx, x)
                miny, maxy = min(miny, y), max(maxy, y)
    prev = line

print(f"bild {w}x{h} kanaler={channels} bd={bd}")
if maxx < 0:
    print("inga pixlar över tröskeln i området")
else:
    print(f"ljust område i region: [{minx},{miny}][{maxx},{maxy}]")
