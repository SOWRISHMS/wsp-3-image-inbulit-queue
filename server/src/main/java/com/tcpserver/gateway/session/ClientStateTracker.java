package com.websocket.gateway.session;

import java.util.concurrent.atomic.AtomicBoolean;

public class ClientStateTracker {
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean connected = new AtomicBoolean(false);
    public AtomicBoolean paused(){ return paused; }
    public AtomicBoolean connected(){ return connected; }
}
