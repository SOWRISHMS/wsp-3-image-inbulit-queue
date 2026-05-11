import time
import datetime
import threading
import os
from . import state
from .network import send_command, _send_image_frame

def send_image_with_retry(data: bytes, img_num: int) -> bool:
    evt = threading.Event()
    with state._ack_lock:
        state._pending_acks[img_num] = evt
        state._ack_results.pop(img_num, None)
    try:
        _send_image_frame(img_num, data)
        print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 📤 Sent image #{img_num} ({len(data):,} bytes, CRC32 attached)")
    except Exception as e:
        with state._ack_lock:
            state._pending_acks.pop(img_num, None)
        print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ❌ Send error for image #{img_num}: {e}")
        return False

    # Wait for ACK/NACK or timeout
    got = evt.wait(timeout=state.ACK_ACK_timeout)
    
    with state._ack_lock:
        state._pending_acks.pop(img_num, None)
        ack_ok = state._ack_results.get(img_num, False)
        state._ack_results.pop(img_num, None)

    if not got:
        print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⏱  Timeout waiting for ACK on image #{img_num}")
        return False
    elif ack_ok:
        print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ✅ Image #{img_num} confirmed by server.")
        return True
    else:
        print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⚠  Server rejected image #{img_num}.")
        return False

def send_loop():
    try:
        while not state._stop_event.is_set():
            try:
                user_input = input()
            except EOFError:
                break
            if state._stop_event.is_set():
                break
            stripped = user_input.strip()
            if '-' in stripped:
                prefix, arg = stripped.split('-', 1)
                prefix = prefix.strip()
                arg = arg.strip()
            else:
                prefix = stripped
                arg = ''
            if prefix == '1':
                stripped = f'MSG:{arg}' if arg else 'MSG:'
            elif prefix == '2':
                stripped = f'MSGD:{arg}' if arg else 'MSGD:'
            elif prefix == '3':
                stripped = f'MSGG:{arg}' if arg else 'MSGG:'
            elif prefix == '4':
                stripped = 'LOG'
            elif prefix == '5':
                stripped = f'IMAGE:{arg}' if arg else 'IMAGE:'
            elif prefix == '6':
                stripped = f'LOOPIMAGE:{arg}' if arg else 'LOOPIMAGE:'
            elif prefix == '7':
                stripped = f'FASTLOOPIMAGE:{arg}' if arg else 'FASTLOOPIMAGE:'
            elif prefix == '8':
                stripped = 'AUTOIMAGE'
            elif prefix == '9':
                stripped = 'STOPLOOP'
            elif prefix == '10':
                stripped = 'PAUSE'
            elif prefix == '11':
                stripped = 'RESUME'
            elif prefix == '12':
                stripped = 'EXIT'
            elif prefix == '13':
                stripped = f'SET_ACK_DELAY:{arg}' if arg else 'SET_ACK_DELAY:'
            cmd_upper = stripped.upper()
            if state.is_paused and (not (cmd_upper == 'RESUME' or cmd_upper == 'PAUSE' or cmd_upper == 'EXIT' or (cmd_upper == 'LOG'))):
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ❌ You are paused. Send RESUME (11) to continue.")
                continue
            if cmd_upper == 'STOPLOOP':
                if not state._loop_image_stop.is_set():
                    state._loop_image_stop.set()
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 🛑 Stop signal sent. Finishing current loop iteration...")
                else:
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] No active image loop to stop.")
                continue
            if stripped.upper().startswith('LOOPIMAGE:'):
                path = stripped[10:].strip().strip('"').strip("'")
                if not os.path.exists(path):
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] File not found: {path}")
                    continue
                if not state._loop_image_stop.is_set():
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⚠  A LOOPIMAGE loop is already running. Type STOPLOOP first.")
                    continue
                state._loop_image_stop.clear()
                with open(path, 'rb') as f:
                    loop_data = f.read()
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 🔁 Starting LOOPIMAGE loop for '{path}' ({len(loop_data):,} bytes). Type STOPLOOP to stop.")

                def _image_loop(data: bytes):
                    min_interval = 1.0 / state.LOOP_IMAGE_MAX_FPS
                    iteration = 0
                    while not state._stop_event.is_set() and (not state._loop_image_stop.is_set()):
                        frame_start = time.monotonic()
                        iteration += 1
                        with state.IMAGE_COUNTER_LOCK:
                            num = state.IMAGE_COUNTER
                            state.IMAGE_COUNTER += 1
                        print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 🔁 LOOPIMAGE iteration #{iteration} (frame #{num})")
                        ok = send_image_with_retry(data, num)
                        if not ok:
                            print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ❌ LOOPIMAGE: frame #{num} failed. Stopping loop.")
                            break
                        elapsed = time.monotonic() - frame_start
                        sleep_for = min_interval - elapsed
                        if sleep_for > 0 and (not state._loop_image_stop.is_set()):
                            time.sleep(sleep_for)
                    state._loop_image_stop.set()
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 🛑 LOOPIMAGE loop ended.")
                loop_thread = threading.Thread(target=_image_loop, args=(loop_data,), daemon=True)
                loop_thread.start()
                continue
            if stripped.upper().startswith('FASTLOOPIMAGE:'):
                path = stripped[14:].strip().strip('"').strip("'")
                if not os.path.exists(path):
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] File not found: {path}")
                    continue
                if not state._loop_image_stop.is_set():
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⚠  A loop is already running. Type STOPLOOP first.")
                    continue
                state._loop_image_stop.clear()
                with open(path, 'rb') as f:
                    fast_loop_data = f.read()
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⚡ Starting FASTLOOPIMAGE (fire-and-forget, ≤{state.LOOP_IMAGE_MAX_FPS} fps) for '{path}' ({len(fast_loop_data):,} bytes). Type STOPLOOP to stop.")
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⚠  FASTLOOPIMAGE: ACK/NACK not checked — frames may be silently lost.")

                def _fast_image_loop(data: bytes):
                    min_interval = 1.0 / state.LOOP_IMAGE_MAX_FPS
                    iteration = 0
                    while not state._stop_event.is_set() and (not state._loop_image_stop.is_set()):
                        frame_start = time.monotonic()
                        iteration += 1
                        with state.IMAGE_COUNTER_LOCK:
                            num = state.IMAGE_COUNTER
                            state.IMAGE_COUNTER += 1
                        try:
                            _send_image_frame(num, data)
                        except Exception as e:
                            print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ❌ FASTLOOPIMAGE send error: {e}")
                            break
                        elapsed = time.monotonic() - frame_start
                        sleep_for = min_interval - elapsed
                        if sleep_for > 0 and (not state._loop_image_stop.is_set()):
                            time.sleep(sleep_for)
                        if iteration % state.LOOP_IMAGE_MAX_FPS == 0:
                            print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⚡ FASTLOOPIMAGE: sent {iteration} frames so far", end='\r')
                    state._loop_image_stop.set()
                    print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 🛑 FASTLOOPIMAGE loop ended ({iteration} frames sent).")
                fast_thread = threading.Thread(target=_fast_image_loop, args=(fast_loop_data,), daemon=True)
                fast_thread.start()
                continue
            if stripped.upper() == 'AUTOIMAGE':
                if not state._loop_image_stop.is_set():
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⚠  A loop is already running. Type STOPLOOP first.")
                    continue
                state._loop_image_stop.clear()
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] Starting automatic 6MB image sender (15 imgs/sec)... Type STOPLOOP to stop.")
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ⚠  AUTOIMAGE mode: fire-and-forget — ACK/NACK not checked.")

                def auto_send():
                    frames_sent = 0
                    data = b'\xaa' * (6 * 1024 * 1024)
                    while not state._stop_event.is_set() and (not state._loop_image_stop.is_set()):
                        start_time = time.time()
                        for _ in range(15):
                            if state._stop_event.is_set() or state._loop_image_stop.is_set():
                                break
                            try:
                                with state.IMAGE_COUNTER_LOCK:
                                    num = state.IMAGE_COUNTER
                                    state.IMAGE_COUNTER += 1
                                _send_image_frame(num, data)
                                frames_sent += 1
                            except Exception as e:
                                print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] auto_send error: {e}")
                                state._loop_image_stop.set()
                                return
                        elapsed = time.time() - start_time
                        batch_mb = 15 * 6
                        rate = batch_mb / max(elapsed, 0.001)
                        with state.IMAGE_COUNTER_LOCK:
                            last_num = state.IMAGE_COUNTER - 1
                        print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] Sent #{last_num} | {frames_sent * 6} MB total sent | ~{rate:.0f} MB/s | (server silently drops if queue full)", end='\r')
                        if elapsed < 1.0 and (not state._loop_image_stop.is_set()):
                            time.sleep(1.0 - elapsed)
                    state._loop_image_stop.set()
                    print(f"\n[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 🛑 AUTOIMAGE stopped ({frames_sent} total frames sent).")
                t = threading.Thread(target=auto_send, daemon=True)
                t.start()
                continue
            if stripped.upper().startswith('IMAGE:'):
                path = stripped[6:].strip().strip('"').strip("'")
                if os.path.exists(path):
                    with open(path, 'rb') as f:
                        data = f.read()
                    loop_ans = input(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] Do you want to loop this image? (y/n): ").strip().lower()
                    if loop_ans == 'y':
                        times_str = input(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] How many times?: ").strip()
                        try:
                            times = int(times_str)
                            if times <= 0:
                                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] Invalid number of times.")
                                continue
                            print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 🔁 Sending image {times} times...")
                            for i in range(times):
                                if state._stop_event.is_set():
                                    break
                                with state.IMAGE_COUNTER_LOCK:
                                    num = state.IMAGE_COUNTER
                                    state.IMAGE_COUNTER += 1
                                ok = send_image_with_retry(data, num)
                                if not ok:
                                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] ❌ Loop aborted on frame #{num}.")
                                    break
                            print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 🛑 Loop finished.")
                        except ValueError:
                            print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] Please enter a valid integer.")
                    else:
                        with state.IMAGE_COUNTER_LOCK:
                            num = state.IMAGE_COUNTER
                            state.IMAGE_COUNTER += 1
                        send_image_with_retry(data, num)
                else:
                    print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] File not found: {path}")
                continue
            if not stripped:
                continue
            if stripped.upper() != 'EXIT':
                print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] 📤 Sent text: {stripped}")
            send_command(stripped)
            if stripped.upper() == 'EXIT':
                time.sleep(0.3)
                break
    except Exception as e:
        if not state._stop_event.is_set():
            print(f"[{datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]}] [CLIENT] Send error: {e}")
    finally:
        state._stop_event.set()
