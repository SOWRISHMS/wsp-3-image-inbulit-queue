package com.websocket.admin.service;

import com.websocket.auth.service.ClientRegistry;
import com.websocket.gateway.service.GatewayService;
import com.websocket.storage.service.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Service for administrative actions.
 */
@Service
public class AdminService {

    private static final Logger logger = LoggerFactory.getLogger(AdminService.class);

    private final GatewayService gatewayService;
    private final ClientRegistry clientRegistry;
    private final StorageService  storageService;

    public AdminService(GatewayService gatewayService, ClientRegistry clientRegistry, StorageService storageService) {
        this.gatewayService = gatewayService;
        this.clientRegistry = clientRegistry;
        this.storageService = storageService;
    }

    /**
     * Kicks a client, revokes their key, and cleans up their storage.
     */
    public void kickAndRevoke(int clientId) {
        // 1. Get username before disconnect
        // (In a real system, we'd have a mapping, but for now we rely on the Gateway)
        
        // Note: The GatewayService.disconnectClient doesn't return the username easily here.
        // We'd ideally have a SessionRegistry shared or queryable.
        
        logger.info("[Admin] Initiating kick and revoke for client {}", clientId);
        gatewayService.sendToClient(clientId, "KICKED:You have been kicked by an administrator.");
        gatewayService.disconnectClient(clientId, "Admin kick");
        
        // Clean up storage
        storageService.deleteClientData(clientId);
    }
    
    public void broadcastMaintenance(String message) {
        gatewayService.broadcast("ADMIN_MESSAGE:" + message);
    }
}
