"""Reject truncated or corrupt bundled PNGs before building the APK."""
from pathlib import Path
import struct
import zlib

root = Path(__file__).resolve().parents[1]
images = sorted((root / 'app/src/main/res').rglob('*.png'))
assert images, 'No PNG resources found'
for path in images:
    data = path.read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n', f'{path}: invalid PNG signature'
    offset = 8
    compressed = bytearray()
    ended = False
    while offset < len(data):
        assert offset + 12 <= len(data), f'{path}: truncated chunk'
        size = struct.unpack_from('>I', data, offset)[0]
        end = offset + 12 + size
        assert end <= len(data), f'{path}: truncated chunk payload'
        kind = data[offset + 4:offset + 8]
        payload = data[offset + 8:end - 4]
        crc = struct.unpack_from('>I', data, end - 4)[0]
        assert zlib.crc32(kind + payload) == crc, f'{path}: invalid {kind!r} CRC'
        if kind == b'IDAT':
            compressed.extend(payload)
        offset = end
        if kind == b'IEND':
            ended = True
            break
    assert ended and offset == len(data), f'{path}: invalid PNG ending'
    decoder = zlib.decompressobj()
    decoder.decompress(compressed)
    assert decoder.eof and not decoder.unused_data, f'{path}: incomplete image stream'
    print(f'Validated {path.relative_to(root)}')
