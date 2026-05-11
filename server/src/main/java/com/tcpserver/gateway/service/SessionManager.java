package com.websocket.gateway.service;

import com.websocket.gateway.handler.WsClientHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages active WebSocket client sessions.
 */
@Service
public class SessionManager {

    private static final Logger logger = LoggerFactory.getLogger(SessionManager.class);
    private final AtomicInteger clientIdCounter = new AtomicInteger(1);

    /** clientId → handler */
    private final Map<Integer, WsClientHandler> activeClients = new ConcurrentHashMap<>();
    /** username → handler */
    private final Map<String, WsClientHandler> usernameToClient = new ConcurrentHashMap<>();

    public int register(WsClientHandler handler) {
        int id = clientIdCounter.getAndIncrement();
        activeClients.put(id, handler);
        if (handler.username != null) {
            usernameToClient.put(handler.username, handler);
        }
        return id;
    }

    public void remove(int clientId) {
        WsClientHandler handler = activeClients.remove(clientId);
        if (handler != null && handler.username != null) {
            usernameToClient.remove(handler.username);
        }
    }

    public WsClientHandler getClient(int clientId) {
        return activeClients.get(clientId);
    }

    public boolean isUsernameConnected(String username) {
        WsClientHandler h = usernameToClient.get(username);
        return h != null && h.isConnected();
    }

    public Map<Integer, WsClientHandler> getAllActiveClients() {
        return activeClients;
    }
}
