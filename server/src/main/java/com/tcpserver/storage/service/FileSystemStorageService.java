package com.websocket.storage.service;

import com.websocket.config.WsProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;

/**
 * File-system based implementation of StorageService.
 */
@Service
public class FileSystemStorageService implements StorageService {

    private static final Logger logger = LoggerFactory.getLogger(FileSystemStorageService.class);
    private final WsProperties properties;

    public FileSystemStorageService(WsProperties properties) {
        this.properties = properties;
        new File(properties.getOutputDir()).mkdirs();
    }

    @Override
    public String store(int clientId, int imageNumber, byte[] data, String extension) {
        String clientDir = Paths.get(properties.getOutputDir(), "client_" + clientId).toAbsolutePath().toString();
        new File(clientDir).mkdirs();

        String filename = String.format("%05d.%s", imageNumber, extension);
        Path path = Paths.get(clientDir, filename);

        try (FileOutputStream fos = new FileOutputStream(path.toFile())) {
            fos.write(data);
            if (properties.isFsyncOnWrite()) {
                fos.getFD().sync();
            }
            return path.toString();
        } catch (IOException e) {
            logger.error("Failed to store file {}: {}", path, e.getMessage());
            return null;
        }
    }

    @Override
    public byte[] load(String path) {
        try {
            return Files.readAllBytes(Paths.get(path));
        } catch (IOException e) {
            logger.error("Failed to load file {}: {}", path, e.getMessage());
            return null;
        }
    }

    @Override
    public void deleteClientData(int clientId) {
        Path clientDir = Paths.get(properties.getOutputDir(), "client_" + clientId);
        if (Files.exists(clientDir)) {
            try {
                Files.walk(clientDir)
                        .sorted(Comparator.reverseOrder())
                        .map(Path::toFile)
                        .forEach(File::delete);
                logger.info("Deleted all data for client {}", clientId);
            } catch (IOException e) {
                logger.error("Failed to delete data for client {}: {}", clientId, e.getMessage());
            }
        }
    }
}
