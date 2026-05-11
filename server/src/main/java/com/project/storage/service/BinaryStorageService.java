package com.websocket.storage.service;

public interface BinaryStorageService {
    String persist(int clientId, int imageNumber, byte[] payload, String extension);
}
