package com.websocket.storage.service;

import com.websocket.storage.service.StorageService;
import org.springframework.stereotype.Component;

@Component
public class FileSystemBinaryStorageServiceAdapter implements BinaryStorageService {
    private final StorageService storageService;

    public FileSystemBinaryStorageServiceAdapter(StorageService storageService) {
        this.storageService = storageService;
    }

    @Override
    public String persist(int clientId, int imageNumber, byte[] payload, String extension) {
        return storageService.store(clientId, imageNumber, payload, extension);
    }
}
