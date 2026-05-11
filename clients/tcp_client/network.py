import struct
import zlib
import asyncio
from . import state

def _enqueue(frame: bytes) -> None:
    loop = state._loop
    q = state._send_queue
    if loop is None or q is None:
        raise RuntimeError('WebSocket bridge not initialized (state._loop/_send_queue are None)')
    loop.call_soon_threadsafe(q.put_nowait, frame)

def send_command(command_str: str) -> None:
    payload = command_str.encode('utf-8')
    header = struct.pack('>BI', 1, len(payload))
    _enqueue(header + payload)

def _send_image_frame(img_num: int, data: bytes) -> None:
    crc = zlib.crc32(data) & 4294967295
    payload = struct.pack('>I', img_num) + data + struct.pack('>I', crc)
    header = struct.pack('>BI', 2, len(payload))
    _enqueue(header + payload)
