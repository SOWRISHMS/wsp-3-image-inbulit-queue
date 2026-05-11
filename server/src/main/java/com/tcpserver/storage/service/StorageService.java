package com.websocket.storage.service;

/**
 * Interface for file persistence logic.
 */
public interface StorageService {
    /**
     * Store raw binary data.
     * @return The absolute path or identifier of the stored file.
     */
    String store(int clientId, int imageNumber, byte[] data, String extension);

    /**
     * Load raw binary data.
     */
    byte[] load(String path);
    
    /**
     * Delete data for a specific client.
     */
    void deleteClientData(int clientId);
}
