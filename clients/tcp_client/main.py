"""
WebSocket Broker-Consumer Client
Implements full API-key registration and JWT sign-in flow before connecting.
"""
import sys
import time
import threading
import asyncio
import datetime
import re
import os

import requests
import websockets
from dotenv import dotenv_values, set_key

if __package__:
    from . import state
    from .receiver import receive_loop
    from .sender import send_loop
else:
    # Running as a standalone script: python tcp_client/main.py
    # Insert the parent directory so sibling modules resolve correctly.
    sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    from tcp_client import state
    from tcp_client.receiver import receive_loop
    from tcp_client.sender import send_loop

# ── Constants ─────────────────────────────────────────────────────────────────
_ARG_HOST = sys.argv[1] if len(sys.argv) > 1 else None
_ARG_PORT = int(sys.argv[2]) if len(sys.argv) > 2 else None

# Path to the client-side .env file (sibling of the tcp_client package)
_CLIENT_ENV_PATH = os.path.join(os.path.dirname(os.path.dirname(__file__)), '.env')

_USERNAME_RE = re.compile(r'^[a-zA-Z0-9_]{3,32}$')

# ── Timestamp helper ──────────────────────────────────────────────────────────
def _ts():
    return datetime.datetime.now().strftime('%H:%M:%S.%f')[:-3]


# ── .env helpers ──────────────────────────────────────────────────────────────

def _load_env():
    """Load API_KEY and USERNAME from the client .env file into state."""
    env = dotenv_values(_CLIENT_ENV_PATH)
    state.API_KEY  = env.get('API_KEY') or None
    state.USERNAME = env.get('USERNAME') or None


def _has_saved_credentials() -> bool:
    """Return True if .env contains a non-empty API_KEY and USERNAME."""
    return bool(state.API_KEY and state.USERNAME)


def _save_env(api_key: str, username: str):
    """Persist API_KEY and USERNAME to the client .env file."""
    # Ensure the file exists
    if not os.path.exists(_CLIENT_ENV_PATH):
        try:
            open(_CLIENT_ENV_PATH, 'w').close()
        except Exception as e:
            print(f'[ERROR] Could not create .env file: {e}')
            return

    # On Windows (especially with OneDrive), set_key can fail with PermissionError
    # due to file locks during the atomic replace. We retry a few times.
    for i in range(5):
        try:
            set_key(_CLIENT_ENV_PATH, 'API_KEY',  api_key)
            set_key(_CLIENT_ENV_PATH, 'USERNAME', username)
            break
        except PermissionError:
            if i == 4:
                print(f'\n[ERROR] Permission denied writing to {_CLIENT_ENV_PATH}.')
                print('        Close any programs that might be using the file and try again.')
                return
            time.sleep(0.2)
        except Exception as e:
            print(f'[ERROR] Failed to save .env: {e}')
            return

    state.API_KEY  = api_key
    state.USERNAME = username


# ── API key validation ────────────────────────────────────────────────────────

def _validate_api_key(key: str) -> bool:
    return key.startswith('sk_') and len(key) >= 20


# ── Registration flow ─────────────────────────────────────────────────────────

def _register_flow(base_url: str):
    """
    Interactive registration:
      - Checks whether the API key is already ACTIVE on the server.
        If so, warns the user and aborts (avoids double-registration).
      - Prompts for API key + username.
      - POSTs to /auth/register.
      - On success, saves credentials to .env.
    """
    print()
    print('╔══════════════════════════════════════╗')
    print('║           REGISTRATION               ║')
    print('╚══════════════════════════════════════╝')
    print('Go to the server admin panel, click "Generate API Key",')
    print('and paste the key shown here.\n')

    while True:
        # ── API key ──────────────────────────────────────────────────────────
        while True:
            api_key = input('  API Key: ').strip()
            if _validate_api_key(api_key):
                break
            print('[AUTH] Invalid format. Key must start with sk_ and be at least 20 characters.')

        # ── Username ─────────────────────────────────────────────────────────
        while True:
            username = input('  Username: ').strip()
            if _USERNAME_RE.match(username):
                break
            print('[AUTH] Username must be 3-32 characters: letters, digits, underscore only.')

        # ── POST /auth/register ───────────────────────────────────────────────
        try:
            resp = requests.post(
                f'{base_url}/auth/register',
                json={'api_key': api_key, 'username': username},
                timeout=10
            )
            data = resp.json()
        except Exception as e:
            print(f'[AUTH] Could not reach server: {e}')
            retry = input('Retry? (y/n): ').strip().lower()
            if retry != 'y':
                sys.exit(1)
            continue

        status = data.get('status')
        msg    = data.get('message', 'Unknown error')

        if status == 'ok':
            _save_env(api_key, username)
            print('\n[AUTH] Registration successful. Signing in...\n')
            return

        # ── Specific failure cases ────────────────────────────────────────────
        if 'already claimed' in msg:
            # Key is ACTIVE — the user may just need to sign in, not re-register.
            print()
            print('[AUTH] That API key is already registered.')
            print('       If this is your key, choose "Sign in" from the main menu instead.')
            print('       If you want to register a different key, enter a new one below.\n')
        elif 'Username taken' in msg:
            print('[AUTH] That username is already taken. Choose another.\n')
        elif 'revoked' in msg.lower():
            print('[AUTH] That API key has been revoked. Contact your administrator.')
            sys.exit(1)
        else:
            print(f'[AUTH] Registration failed: {msg}')
            retry = input('Try again? (y/n): ').strip().lower()
            if retry != 'y':
                sys.exit(1)


# ── Sign-in / JWT flow ────────────────────────────────────────────────────────

def _sign_in(base_url: str) -> str:
    """
    Read API_KEY + USERNAME from state (loaded from .env).
    POST /auth/token -> returns JWT string.
    Exits with error message if access is revoked.
    """
    api_key  = state.API_KEY
    username = state.USERNAME

    if not api_key or not username:
        print('[AUTH] No saved credentials found. Please register first.')
        sys.exit(1)

    try:
        resp = requests.post(
            f'{base_url}/auth/token',
            json={'api_key': api_key, 'username': username},
            timeout=10
        )
        data = resp.json()
    except Exception as e:
        print(f'[AUTH] Could not reach server for sign-in: {e}')
        sys.exit(1)

    if 'token' in data:
        jwt      = data['token']
        expires  = data.get('expires_in', 3600)
        # Store expiry with a 30-second safety margin
        state.JWT_TOKEN  = jwt
        state.JWT_EXPIRY = time.monotonic() + expires - 30
        print(f'[{_ts()}] [AUTH] Signed in as \'{username}\'. Token valid for {expires}s.')
        return jwt
    else:
        msg = data.get('message', 'Unknown error')
        if 'revoked' in msg.lower():
            print(f'[AUTH] Your access has been revoked. Contact your administrator.')
        else:
            print(f'[AUTH] Sign-in failed: {msg}')
        sys.exit(1)


def _refresh_token_if_needed(base_url: str):
    """Silently refresh the JWT if it is near expiry."""
    if state.JWT_EXPIRY is None or time.monotonic() >= state.JWT_EXPIRY:
        print(f'[{_ts()}] [AUTH] Token expired — refreshing silently...')
        _sign_in(base_url)


def _start_token_refresher(base_url: str):
    """Start a background thread that proactively refreshes the JWT before it expires."""
    REFRESH_BEFORE_EXPIRY = 15
    CHECK_INTERVAL = 5

    def _loop():
        while not state._stop_event.is_set():
            time.sleep(CHECK_INTERVAL)
            if state._stop_event.is_set():
                break
            expiry = state.JWT_EXPIRY
            if expiry is None:
                continue
            remaining = expiry - time.monotonic()
            if remaining <= REFRESH_BEFORE_EXPIRY:
                print(f'\n[AUTH] Token expiring in ~{max(0, int(remaining))}s — refreshing silently...')
                _sign_in(base_url)
                print(f'[AUTH] Token refreshed. Session continues uninterrupted.')
                # JWT is only needed at handshake time — no need to disconnect.
                break

    threading.Thread(target=_loop, daemon=True, name='TokenRefresher').start()


def _auth_menu(base_url: str) -> str:
    """
    Show a Sign in / Register menu and return a valid JWT.

    Logic:
      Sign in  -> requires saved credentials in .env; if missing, tells the
                  user to register first and loops back to the menu.
      Register -> if .env already has credentials, warns before overwriting;
                  after successful registration, signs in automatically.
    """
    while True:
        print()
        print('  [1] Sign in')
        print('  [2] Register')
        print()
        choice = input('  Choose (1/2): ').strip()

        # ── Sign in ───────────────────────────────────────────────────────────
        if choice == '1':
            if not _has_saved_credentials():
                print()
                print('[AUTH] No saved credentials found in .env.')
                print('       You need to register before you can sign in.')
                print('       Please choose Register (2) to set up your account.')
                continue
            return _sign_in(base_url)

        # ── Register ──────────────────────────────────────────────────────────
        elif choice == '2':
            if _has_saved_credentials():
                print()
                print('[AUTH] This machine already has saved credentials:')
                print(f'         Username : {state.USERNAME}')
                print(f'         API Key  : {state.API_KEY[:8]}...')
                print()
                print('       Registering again will overwrite them.')
                confirm = input('  Continue with new registration? (y/n): ').strip().lower()
                if confirm != 'y':
                    print('[AUTH] Registration cancelled. Returning to menu.')
                    continue
            _register_flow(base_url)
            return _sign_in(base_url)

        else:
            print('  Please enter 1 or 2.')


# ── WebSocket session ─────────────────────────────────────────────────────────

async def ws_sender(ws, send_queue: asyncio.Queue):
    while True:
        frame = await send_queue.get()
        if frame is None:
            break
        try:
            await ws.send(frame)
        except Exception as e:
            if not state._stop_event.is_set():
                print(f'[WS] Send error: {e}')
            break


async def ws_reader(ws, recv_queue: asyncio.Queue):
    try:
        async for message in ws:
            if isinstance(message, bytes):
                await recv_queue.put(message)
    except Exception as e:
        if not state._stop_event.is_set():
            print(f'[WS] Receive error: {e}')
    finally:
        await recv_queue.put(None)


async def ws_session(url: str, jwt: str, connected_event: threading.Event):
    send_queue = asyncio.Queue()
    recv_queue = asyncio.Queue()
    state._send_queue = send_queue

    headers = {'Authorization': f'Bearer {jwt}'}

    try:
        async with websockets.connect(
            url,
            additional_headers=headers,
            max_size=25 * 1024 * 1024,
            ping_interval=20,
            ping_timeout=40
        ) as ws:
            connected_event.set()
            recv_task     = asyncio.create_task(ws_reader(ws, recv_queue))
            dispatch_task = asyncio.create_task(receive_loop(recv_queue))
            send_task     = asyncio.create_task(ws_sender(ws, send_queue))

            while not state._stop_event.is_set():
                await asyncio.sleep(0.1)

            await send_queue.put(None)
            await asyncio.gather(send_task, recv_task, dispatch_task, return_exceptions=True)

    except websockets.exceptions.InvalidStatus as e:
        status = getattr(e.response, 'status_code', None)
        if status == 401:
            print(f'[{_ts()}] [AUTH] Invalid or expired token. Signing in again...')
            # Signal the main loop to refresh the token and reconnect
            state._stop_event.set()
            state._needs_token_refresh = True
        else:
            print(f'[{_ts()}] [CLIENT] WebSocket rejected: {e}')
            state._stop_event.set()
    except Exception as e:
        if not state._stop_event.is_set():
            print(f'[{_ts()}] [CLIENT] WebSocket connection error: {e}')
    finally:
        connected_event.set()
        state._stop_event.set()
        state._send_queue = None


def _run_asyncio_loop(url: str, jwt: str, connected_event: threading.Event):
    loop = asyncio.new_event_loop()
    asyncio.set_event_loop(loop)
    state._loop = loop
    try:
        loop.run_until_complete(ws_session(url, jwt, connected_event))
    finally:
        loop.close()
        state._loop = None


# ── main ──────────────────────────────────────────────────────────────────────

def main():
    # ── Resolve server address ─────────────────────────────────────────────
    if _ARG_HOST is None:
        print('╔══════════════════════════════════════╗')
        print('║   WebSocket Broker-Consumer Client   ║')
        print('╚══════════════════════════════════════╝')
        raw_host = input('  Server IP   [Enter = 127.0.0.1]: ').strip()
        raw_port = input('  Server Port [Enter = 9090]:       ').strip()
        state.SERVER_HOST = raw_host if raw_host else '127.0.0.1'
        state.SERVER_PORT = int(raw_port) if raw_port.isdigit() else 9090
    else:
        state.SERVER_HOST = _ARG_HOST
        state.SERVER_PORT = _ARG_PORT if _ARG_PORT is not None else 9090

    base_url = f'http://{state.SERVER_HOST}:{state.SERVER_PORT}'
    ws_url   = f'ws://{state.SERVER_HOST}:{state.SERVER_PORT}/ws'

    # ── Auth: load .env then show Sign in / Register menu ─────────────────
    _load_env()
    jwt = _auth_menu(base_url)

    # ── Connection loop with silent token refresh ──────────────────────────
    while True:
        # Reset all state
        state.CLIENT_ID   = None
        state._stop_event.clear()
        state.server_auto_registered.clear()
        state.welcome_received.clear()
        state._needs_token_refresh = False
        with state._ack_lock:
            state._pending_acks.clear()
            state._ack_results.clear()
        state._loop_image_stop.set()
        state.is_paused = False
        state._session_expired = False

        connected_event = threading.Event()
        print(f'[{_ts()}] [CLIENT] Connecting to {ws_url} ...')

        loop_thread = threading.Thread(
            target=_run_asyncio_loop,
            args=(ws_url, jwt, connected_event),
            daemon=True,
            name='AsyncioWsLoop'
        )
        loop_thread.start()

        if not connected_event.wait(timeout=10):
            print(f'[{_ts()}] [CLIENT] ERROR: Timed out connecting to {ws_url}.')
            state._stop_event.set()
            loop_thread.join(timeout=3)

        elif state._stop_event.is_set() and state._needs_token_refresh:
            # 401 → silent token refresh → retry
            loop_thread.join(timeout=3)
            print(f'[{_ts()}] [AUTH] Refreshing token...')
            jwt = _sign_in(base_url)
            continue  # retry connection with new JWT

        elif state._stop_event.is_set():
            print(f'[{_ts()}] [CLIENT] ERROR: Could not connect to {ws_url}.')
            loop_thread.join(timeout=3)

        else:
            print(f'[{_ts()}] [CLIENT] Connected.')

            # Wait for server to assign CLIENT_ID (from ID: frame)
            deadline = time.monotonic() + 5.0
            while True:
                with state.client_id_lock:
                    if state.CLIENT_ID is not None:
                        break
                if time.monotonic() >= deadline:
                    break
                time.sleep(0.05)

            with state.client_id_lock:
                cid = state.CLIENT_ID

            if cid is None:
                print(f'[{_ts()}] [CLIENT] ERROR: No Client ID received from server.')
                state._stop_event.set()
                loop_thread.join(timeout=3)
            else:
                state.welcome_received.wait(timeout=5.0)
                _start_token_refresher(base_url)
                send_loop()   # blocks until EXIT / disconnect

            state._stop_event.set()
            loop_thread.join(timeout=5)
            print(f'[{_ts()}] [CLIENT] Disconnected.')

        if state._session_expired:
            print(f'[{_ts()}] [CLIENT] Waiting 60s before asking for reconnect...')
            time.sleep(60)

        retry = input(f'[{_ts()}] [CLIENT] Do you want to reconnect? (y/n): ').strip().lower()
        if retry == 'y':
            if state._session_expired:
                jwt = _sign_in(base_url)   # fetch a fresh token after the long wait
            continue
        else:
            print(f'[{_ts()}] [CLIENT] Goodbye!')
            break

        # Before retrying, silently refresh token if near expiry
        _refresh_token_if_needed(base_url)
        jwt = state.JWT_TOKEN


if __name__ == '__main__':
    main()