package com.websocket.gateway.service;

import com.websocket.common.event.ImageProcessingCompletedEvent;
import com.websocket.common.messaging.InternalEventBus;
import com.websocket.gateway.handler.WsClientHandler;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Default implementation of GatewayService.
 * Acts as the bridge between internal events and outbound WebSocket messages.
 */
@Service
public class DefaultGatewayService implements GatewayService {

    private static final Logger logger = LoggerFactory.getLogger(DefaultGatewayService.class);

    private final SessionManager  sessionManager;
    private final InternalEventBus eventBus;

    public DefaultGatewayService(SessionManager sessionManager, InternalEventBus eventBus) {
        this.sessionManager = sessionManager;
        this.eventBus       = eventBus;
    }

    @PostConstruct
    public void init() {
        // Subscribe to results from the processing module
        eventBus.subscribe(ImageProcessingCompletedEvent.class, this::handleProcessingResult);
        logger.info("DefaultGatewayService initialized and listening for processing results.");
    }

    @Override
    public void sendToClient(int clientId, String message) {
        WsClientHandler handler = sessionManager.getClient(clientId);
        if (handler != null) {
            handler.sendMessage(message);
        }
    }

    @Override
    public void broadcast(String message) {
        sessionManager.getAllActiveClients().values().forEach(h -> h.sendMessage(message));
    }

    @Override
    public void disconnectClient(int clientId, String reason) {
        WsClientHandler handler = sessionManager.getClient(clientId);
        if (handler != null) {
            handler.disconnect(reason);
        }
    }

    @Override
    public boolean isUsernameConnected(String username) {
        return sessionManager.isUsernameConnected(username);
    }

    private void handleProcessingResult(ImageProcessingCompletedEvent event) {
        logger.info("[Gateway] Processing result for client {}: {}", event.getClientId(), event.getResultMessage());
        sendToClient(event.getClientId(), "IMAGE_RESULT:" + event.getResultMessage());
    }
}
