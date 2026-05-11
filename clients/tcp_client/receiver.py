import struct
import datetime
from . import state

async def receive_loop(recv_queue):
    try:
        while not state._stop_event.is_set():
            try:
                raw = await recv_queue.get()
            except Exception:
                break
            if raw is None:
                break
            if len(raw) < 5:
                continue
            msg_type = raw[0]
            length, = struct.unpack('>I', raw[1:5])
            payload_data = raw[5:]
            if len(payload_data) != length:
                continue
            if msg_type != 1:
                continue
            line = payload_data.decode('utf-8').strip()
            if not line:
                continue
            if line.startswith('ID:'):
                with state.client_id_lock:
                    state.CLIENT_ID = int(line[3:])
                print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] Assigned Client ID: {state.CLIENT_ID}")
            elif line.startswith('WELCOME:'):
                msg = line[8:]
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] {msg}")
                if msg.startswith('Welcome back,'):
                    state.server_auto_registered.set()
                state.welcome_received.set()
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] Connected! Commands:\n  1-<text> (MSG)         2-<text> (MSGD)         3-<text> (MSGG)\n  4 (LOG)                5-<path> (IMAGE)        6-<path> (LOOPIMAGE)\n  7-<path> (FASTLOOPIMAGE)                       8 (AUTOIMAGE)\n  9 (STOPLOOP)           10 (PAUSE)              11 (RESUME)\n  12 (EXIT)              13-<secs> (SET_ACK_DELAY, default=10)\n")
            elif line.startswith('PAUSED:'):
                state.is_paused = True
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⏸  {line[7:]}")
            elif line.startswith('RESUMED:'):
                state.is_paused = False
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ▶  {line[8:]}")
            elif line.startswith('PAUSED_ACK:'):
                try:
                    img_num = int(line.split(':')[1])
                    print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⏸  Frame #{img_num} discarded (client paused)")
                except (ValueError, IndexError):
                    pass
            elif line.startswith('IMAGE_ACK:'):
                try:
                    img_num = int(line.split(':')[1])
                    with state._ack_lock:
                        state._ack_results[img_num] = True
                        evt = state._pending_acks.get(img_num)
                    if evt:
                        evt.set()
                    print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ✅ IMAGE_ACK #{img_num}")
                except (ValueError, IndexError):
                    pass
            elif line.startswith('IMAGE_NACK:'):
                parts = line.split(':')
                try:
                    img_num = int(parts[1])
                    reason = parts[2] if len(parts) > 2 else 'UNKNOWN'
                    with state._ack_lock:
                        state._ack_results[img_num] = False
                        evt = state._pending_acks.get(img_num)
                    if evt:
                        evt.set()
                    print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⚠  IMAGE_NACK #{img_num} — {reason}")
                except (ValueError, IndexError):
                    pass
            elif line.startswith('BYE:'):
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] 👋 {line[4:]}")
                state._stop_event.set()
                break
            elif line.startswith('KICKED:'):
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⚠  KICKED — {line[7:]}")
                state._stop_event.set()
                break
            elif line.startswith('SERVER_SHUTDOWN:'):
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] 🔴 {line[16:]}")
                state._stop_event.set()
                break
            elif line == 'SESSION_EXPIRED':
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⏰ Session expired. Reconnecting in 60 seconds...")
                state._session_expired = True
                state._stop_event.set()
            elif line.startswith('ERROR:'):
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ❌ {line[6:]}")
            elif line.upper().startswith('MSG:'):
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⚡ INSTANT: {line[4:]}")
            elif line.upper().startswith('MSGD:'):
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⏳ DELAYED: {line[5:]}")
            elif line.upper().startswith('LOG_REPLY:'):
                print(f'[SERVER] 📜 {line[10:]}')
            elif line.startswith('IMAGE_RESULT:'):
                parts = line.split(':', 2)
                try:
                    img_num = int(parts[1])
                    result = parts[2] if len(parts) > 2 else '(no result)'
                    if result.startswith('STORED:'):
                        print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] 💾 Image #{img_num} processed — {result[7:]}")
                    elif result.startswith('ERROR:'):
                        print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ❌ Image #{img_num} processing failed — {result[6:]}")
                    else:
                        print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] 📋 Image #{img_num} result: {result}")
                except (ValueError, IndexError):
                    print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] 📋 {line}")
            elif line.upper().startswith('ACK_DELAY_SET:'):
                msg = line[14:]
                try:
                    new_delay = int(''.join(filter(str.isdigit, msg.split(' second')[0].split()[-1])))
                    state.ACK_ACK_timeout = new_delay + 5
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⏱  {msg} (client wait timeout updated to {state.ACK_ACK_timeout}s)")
                except (ValueError, IndexError):
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] ⏱  {msg}")
            elif line.upper().startswith('DISPATCHED:'):
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] 📦 DISPATCHED: {line[11:]}")
            else:
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [SERVER] → {line}")
    except Exception as e:
        if not state._stop_event.is_set():
            print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] Lost connection to server: {e}")
    finally:
        state._stop_event.set()
