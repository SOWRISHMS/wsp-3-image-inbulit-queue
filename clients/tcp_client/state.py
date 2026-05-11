import asyncio
import threading

# ── Server connection ─────────────────────────────────────────────────────────
SERVER_HOST: str = ''
SERVER_PORT: int = 9090

# ── Client identity (set after sign-in) ──────────────────────────────────────
CLIENT_ID    = None
API_KEY: str | None  = None       # loaded from .env on startup
USERNAME: str | None = None       # loaded from .env on startup

# ── JWT state (refreshed automatically) ──────────────────────────────────────
JWT_TOKEN:  str | None   = None   # current Bearer token
JWT_EXPIRY: float | None = None   # monotonic timestamp when the token expires
_needs_token_refresh: bool = False # set to True when background refresh triggers a reconnect

# ── Threading / asyncio ───────────────────────────────────────────────────────
_stop_event         = threading.Event()
client_id_lock      = threading.Lock()
server_auto_registered = threading.Event()
welcome_received    = threading.Event()

ACK_ACK_timeout     = 60.0
MAX_IMAGE_RETRIES   = 3
LOOP_IMAGE_MAX_FPS  = 15
IMAGE_COUNTER       = 1
IMAGE_COUNTER_LOCK  = threading.Lock()

_pending_acks: dict[int, threading.Event] = {}
_ack_results:  dict[int, bool]            = {}
_ack_lock      = threading.Lock()

_loop_image_stop = threading.Event()
_loop_image_stop.set()

is_paused: bool = False
_session_expired: bool = False

_loop:       asyncio.AbstractEventLoop | None = None
_send_queue: asyncio.Queue | None             = None
