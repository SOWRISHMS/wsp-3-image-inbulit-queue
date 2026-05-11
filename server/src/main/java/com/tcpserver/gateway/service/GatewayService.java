package com.websocket.gateway.service;

/**
 * Interface for client connection and message management.
 */
public interface GatewayService {
    /**
     * Send a protocol frame to a specific client.
     */
    void sendToClient(int clientId, String message);

    /**
     * Broadcast a message to all connected clients.
     */
    void broadcast(String message);

    /**
     * Terminate a client connection.
     */
    void disconnectClient(int clientId, String reason);
    
    /**
     * Check if a username is currently connected.
     */
    boolean isUsernameConnected(String username);
}
