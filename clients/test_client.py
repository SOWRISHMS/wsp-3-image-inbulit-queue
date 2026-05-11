import sys
import time
import struct
import zlib
import asyncio
import websockets

USERNAME = sys.argv[1] if len(sys.argv) > 1 and (not sys.argv[1].startswith('--')) else 'AutoBot'
SERVER_HOST = sys.argv[2] if len(sys.argv) > 2 and (not sys.argv[2].startswith('--')) else '127.0.0.1'
SERVER_PORT = int(sys.argv[3]) if len(sys.argv) > 3 and (not sys.argv[3].startswith('--')) else 9090
HEADLESS = '--dummy' in sys.argv

CLIENT_ID = None
MAX_RETRIES = 3
ACK_TIMEOUT = 8.0

_stop_event = asyncio.Event()
_pending_acks: dict[int, asyncio.Event] = {}
_ack_results: dict[int, bool] = {}

async def receive_loop(ws):
    global CLIENT_ID
    try:
        async for message in ws:
            if not isinstance(message, bytes):
                continue
            if len(message) < 5:
                continue
            msg_type, length = struct.unpack('>BI', message[:5])
            payload_data = message[5:]
            if msg_type != 1:
                continue
            
            line = payload_data.decode('utf-8').strip()
            if not line:
                continue
            
            if line.startswith('ID:'):
                CLIENT_ID = int(line[3:])
                print(f'  ← [ID assigned] {CLIENT_ID}')
            elif line.startswith('WELCOME:'):
                print(f'  ← [WELCOME] {line[8:]}')
            elif line.startswith('IMAGE_ACK:'):
                try:
                    img_num = int(line.split(':')[1])
                    _ack_results[img_num] = True
                    evt = _pending_acks.get(img_num)
                    if evt:
                        evt.set()
                except (ValueError, IndexError):
                    pass
            elif line.startswith('IMAGE_NACK:'):
                parts = line.split(':')
                try:
                    img_num = int(parts[1])
                    reason = parts[2] if len(parts) > 2 else 'UNKNOWN'
                    _ack_results[img_num] = False
                    evt = _pending_acks.get(img_num)
                    if evt:
                        evt.set()
                    print(f'  ← [IMAGE_NACK] #{img_num} — {reason} (will retry)')
                except (ValueError, IndexError):
                    pass
            elif line.startswith('BYE:'):
                print(f'  ← [BYE] {line[4:]}')
                _stop_event.set()
                break
            elif line.startswith('SERVER_SHUTDOWN:') or line.startswith('KICKED:'):
                print(f'  ← [DISCONNECTED] {line}')
                _stop_event.set()
                break
            else:
                print(f'  ← {line}')
    except websockets.exceptions.ConnectionClosed:
        print("  ← [DISCONNECTED] Connection closed")
        _stop_event.set()
    except Exception as e:
        if not _stop_event.is_set():
            print(f'Receive error: {e}')
        _stop_event.set()

async def send_command(ws, text):
    payload = text.encode('utf-8')
    header = struct.pack('>BI', 1, len(payload))
    await ws.send(header + payload)

async def _send_image_frame(ws, img_num: int, data: bytes):
    crc = zlib.crc32(data) & 4294967295
    payload = struct.pack('>I', img_num) + data + struct.pack('>I', crc)
    header = struct.pack('>BI', 2, len(payload))
    await ws.send(header + payload)

async def send_image_with_retry(ws, data: bytes, img_num: int) -> bool:
    for attempt in range(1, MAX_RETRIES + 1):
        evt = asyncio.Event()
        _pending_acks[img_num] = evt
        _ack_results.pop(img_num, None)
        try:
            await _send_image_frame(ws, img_num, data)
        except Exception as e:
            print(f'\n  [SEND ERROR] image #{img_num}: {e}')
            _pending_acks.pop(img_num, None)
            return False
            
        try:
            await asyncio.wait_for(evt.wait(), timeout=ACK_TIMEOUT)
            got_response = True
        except asyncio.TimeoutError:
            got_response = False
            
        _pending_acks.pop(img_num, None)
        ack_ok = _ack_results.get(img_num)
        
        if not got_response:
            print(f'\n  [TIMEOUT] image #{img_num} (attempt {attempt}/{MAX_RETRIES})')
        elif ack_ok:
            return True
        else:
            print(f'\n  [NACK] image #{img_num} rejected — retrying (attempt {attempt}/{MAX_RETRIES})')
            
        if attempt < MAX_RETRIES:
            await asyncio.sleep(0.5 * attempt)
            
    print(f'\n  [FAILED] image #{img_num} after {MAX_RETRIES} attempts.')
    return False

async def send_task(ws, images_to_send):
    image_counter = 1
    try:
        while not _stop_event.is_set():
            start_time = time.time()
            for _ in range(15):
                if _stop_event.is_set():
                    break
                current_img_num = image_counter
                image_counter += 1
                
                img_data = images_to_send[(current_img_num - 1) % len(images_to_send)]
                success = await send_image_with_retry(ws, img_data, current_img_num)
                print(f'[CLIENT] Sent image #{current_img_num}    ', end='\r')
                
            elapsed = time.time() - start_time
            if elapsed < 1.0:
                await asyncio.sleep(1.0 - elapsed)
    except Exception as e:
        if not _stop_event.is_set():
            print(f'\nSend error: {e}')

def _wait_for_input(loop, stop_event):
    try:
        input()
    except (KeyboardInterrupt, EOFError):
        pass
    loop.call_soon_threadsafe(stop_event.set)

async def main_async():
    global CLIENT_ID
    print(f"\n{'=' * 50}")
    print(f'  Automated Image Test Client: {USERNAME}')
    print(f'  Target: ws://{SERVER_HOST}:{SERVER_PORT}/ws')
    print(f"{'=' * 50}\n")
    
    ws_url = f'ws://{SERVER_HOST}:{SERVER_PORT}/ws'
    try:
        ws = await websockets.connect(ws_url, max_size=25 * 1024 * 1024)
    except Exception as e:
        print(f'ERROR: Server not reachable. ({e})')
        sys.exit(1)
        
    receive_task = asyncio.create_task(receive_loop(ws))
    
    print('[STEP 1] Waiting for client ID...')
    for _ in range(50):
        if CLIENT_ID is not None:
            break
        await asyncio.sleep(0.1)
    else:
        print('ERROR: No ID received.')
        await ws.close()
        return
        
    print(f"\n[STEP 2] Registering as '{USERNAME}'...")
    await send_command(ws, f'USERNAME:{USERNAME}')
    await asyncio.sleep(1)
    
    images_to_send = []
    if HEADLESS:
        print('\n[STEP 3] --dummy flag set: using 6MB dummy data (headless/CI mode).')
        images_to_send = [b'\xaa' * (6 * 1024 * 1024)]
    else:
        import tkinter as tk
        from tkinter import filedialog
        print('\n[STEP 3] Select images from device...')
        root = tk.Tk()
        root.withdraw()
        file_paths = filedialog.askopenfilenames(title='Select Images to Send in Loop')
        if file_paths:
            for p in file_paths:
                with open(p, 'rb') as f:
                    images_to_send.append(f.read())
            print(f'Loaded {len(images_to_send)} images.')
        else:
            print('No files selected. Using 6MB dummy data.')
            images_to_send = [b'\xaa' * (6 * 1024 * 1024)]
            
    print('\n[STEP 4] Sending images repeatedly (15 imgs/sec, with ACK/NACK retry)...')
    print(">>> PRESS 'ENTER' IN THIS TERMINAL TO STOP SENDING <<<\n")
    
    loop = asyncio.get_running_loop()
    loop.run_in_executor(None, _wait_for_input, loop, _stop_event)
    
    sender_task = asyncio.create_task(send_task(ws, images_to_send))
    
    await _stop_event.wait()
    
    print('\n\nStopping sending...')
    try:
        await send_command(ws, 'EXIT')
        await asyncio.sleep(0.5)
    except Exception:
        pass
    finally:
        await ws.close()
        receive_task.cancel()
        sender_task.cancel()

def main():
    try:
        asyncio.run(main_async())
    except KeyboardInterrupt:
        pass

if __name__ == '__main__':
    main()
