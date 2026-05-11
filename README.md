# TCP Multi-Client Server System

A production-ready TCP socket system — **Java Spring Boot server**, **Modular Python clients**, persistent connections, full logging.

---

## Project Structure

```
tcp-system/
├── server/
│   ├── src/main/java/com/tcpserver/
│   │   ├── TcpServerApplication.java    ← Spring Boot Main
│   │   ├── server/                      ← Core Server Logic
│   │   │   ├── TcpGateway.java          ← Connection Acceptor & Queue Manager
│   │   │   ├── ClientHandler.java       ← Per-client Protocol Handler
│   │   │   └── ImageProcessorService.java ← Async Image Processing Worker
│   │   ├── ui/
│   │   │   └── AdminPanel.java          ← Java Swing Admin Dashboard
│   │   └── config/
│   │       └── TcpProperties.java       ← Configuration Properties
│   └── pom.xml                          ← Maven dependencies
├── clients/
│   ├── tcp_client/                      ← Modular Python Client Package
│   │   ├── main.py                      ← Interactive Client Entry Point
│   │   ├── network.py                   ← TCP Socket Framing Helpers
│   │   ├── receiver.py                  ← Server Message Dispatcher
│   │   ├── sender.py                    ← Command & Image Sending Logic
│   │   └── state.py                     ← Global Thread-Safe Client State
│   ├── client.py                        ← Launcher for Interactive Python client (REPL)
│   └── test_client.py                   ← Automated scripted test client
├── build_and_run.sh                     ← Compile + launch script
└── README.md
```

---

## Quick Start

### 1. Compile and run the Java server

```bash
chmod +x build_and_run.sh
./build_and_run.sh
```

Or manually:
```bash
cd server
./mvnw clean package -DskipTests
java -jar target/tcp-image-server-1.0.0.jar
```

### 2. Connect a Python client (interactive)

```bash
python3 clients/client.py                        # localhost:9090, asks for username
python3 clients/client.py 127.0.0.1 9090 Alice   # with username pre-set
```

### 3. Run the automated test client

```bash
python3 clients/test_client.py Alice             # runs scripted scenario
python3 clients/test_client.py BotB 127.0.0.1 9090 --dummy  # headless mode
```

---

## Connection Flow

```
Client connects
    ↓
Server sends:   ID:3
    ↓
Client sends:   USERNAME:Alice
    ↓
Server sends:   WELCOME:Registered as Alice
    ↓
[ Normal messaging begins ]
```

---

## Client Commands

| Command/Shortcut | Native Command         | Server Response / Action                  |
|------------------|------------------------|-------------------------------------------|
| `1-<text>`       | `MSG:<text>`           | Instant reply: `<text> back from server`  |
| `2-<text>`       | `MSGD:<text>`          | 5s delayed reply                          |
| `3-<text>`       | `MSGG:<text>`          | Stores message in queue for Admin Dispatch|
| `4`              | `LOG`                  | Dumps full activity log of the client     |
| `5-<path>`       | `IMAGE:<path>`         | Sends image with CRC verification         |
| `6-<path>`       | `LOOPIMAGE:<path>`     | Sends image repeatedly (with ACK waits)   |
| `7-<path>`       | `FASTLOOPIMAGE:<path>` | Sends image repeatedly (Fire and Forget)  |
| `8`              | `AUTOIMAGE`            | Automatic stress test (15 fps dummy data) |
| `9`              | `STOPLOOP`             | Stops any active looping task             |
| `10`             | `PAUSE`                | PAUSED:Client communications paused.      |
| `11`             | `RESUME`               | RESUMED:Client communications resumed.    |
| `12`             | `EXIT`                 | BYE:Goodbye!  → gracefully closes socket  |

**Note:** If a client is **paused**, the server will completely mute it. It will not receive any dispatched messages, and image frames sent by the client will be immediately discarded with a `PAUSED_ACK:`.

---

## Server Admin Commands (GUI)

The server launches a **Java Swing GUI Admin Panel** automatically when a display is available. 

- **Table View**: Live view of all connected clients (ID, name, IP, ACTIVE/PAUSED state).
- **Kick Selected Client**: Forcefully disconnects the selected client.
- **Dispatch to All Clients**: Drains the MSGG queue and sends all stored messages to active clients.
- **Dispatch to Selected Client**: Sends only the selected client's MSGG queue.
- **Server Logs**: Live scrolling view of server console output.

---

## Logging

All events are written to the console and **`server.log`** using Logback.

Logged events include:
- Server startup / shutdown procedures
- Client connection and auto-registration (IP memory)
- Image stream metrics and queue backpressure warnings
- ACK / NACK mismatches and malformed frame warnings
- PAUSE / RESUME state changes

---

## Architecture

### Java Server (Spring Boot)

- **`TcpGateway`** — Manages TCP socket connections, parses IP addresses for auto-registration, and enqueues ImageTasks.
- **`ClientHandler`** — Handles socket reading and protocol parsing per client. Detects corrupted image frames using CRC32 and responds with `IMAGE_ACK`/`IMAGE_NACK`.
- **`ImageProcessorService`** — Independent asynchronous worker that drains the ImageTask queue, decodes headers, and simulates image processing safely.
- **`AdminPanel`** — Real-time event-driven GUI built with Java Swing. 

### Python Clients (Modularized)

- **`tcp_client/` Package** — A refactored multi-module client separating networking (framing protocol), state management, the receiver thread, and the interactive sender thread.
- **Reliability** — The client features built-in retry mechanisms, listening for `IMAGE_NACK` (CRC failure) or handling timeouts. 
- **Shortcuts** — The interactive REPL maps numeric keys (`1-hi`) into proper text frames (`MSG:hi`).

### Thread Safety & Reliability

| Concern                   | Solution                                  |
|---------------------------|-------------------------------------------|
| Image Stream Queue        | `LinkedBlockingDeque` with strict capacity |
| Client disconnect cleanup | `AtomicBoolean.compareAndSet()` guard     |
| Async UI rendering        | `SwingUtilities.invokeLater()`            |
| Auto-registration         | `Collections.synchronizedMap(LRU Cache)`  |
| Frame integrity           | `zlib.crc32` calculated per frame         |

---

## Requirements

- **Java 17+** (compiled with Maven Wrapper / OpenJDK 21)
- **Python 3.7+** (uses `threading`, `socket`, `struct`, `zlib` — no external dependencies)
