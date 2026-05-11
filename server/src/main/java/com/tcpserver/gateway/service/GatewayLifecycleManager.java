package com.websocket.gateway.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Manages the lifecycle of the WebSocket Gateway.
 */
@Component
public class GatewayLifecycleManager implements SmartLifecycle {

    private static final Logger logger = LoggerFactory.getLogger(GatewayLifecycleManager.class);
    private final SessionManager sessionManager;
    private volatile boolean running = false;

    public GatewayLifecycleManager(SessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    @Override
    public void start() {
        running = true;
        logger.info("=== WebSocket Gateway (Modular) started ===");
    }

    @Override
    public void stop() {
        if (!running) return;
        running = false;
        logger.info("Initiating Gateway shutdown...");
        
        sessionManager.getAllActiveClients().values().forEach(handler -> {
            handler.sendMessage("SERVER_SHUTDOWN:Server is shutting down.");
            handler.disconnect("server shutdown");
        });
        
        sessionManager.getAllActiveClients().clear();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
