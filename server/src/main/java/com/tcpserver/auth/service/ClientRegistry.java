package com.websocket.auth.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.websocket.common.model.ClientEntry;
import com.websocket.config.WsProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service for client registration and identity management.
 */
@Service
public class ClientRegistry {

    private static final Logger logger = LoggerFactory.getLogger(ClientRegistry.class);
    private final WsProperties properties;
    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, ClientEntry> clients = new ConcurrentHashMap<>();

    public ClientRegistry(WsProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void load() {
        File file = new File(properties.getDataDir(), "clients.json");
        if (!file.exists()) return;
        try {
            Map<String, ClientEntry> loaded = mapper.readValue(file, new TypeReference<>() {});
            clients.putAll(loaded);
            logger.info("Loaded {} registered clients.", clients.size());
        } catch (IOException e) {
            logger.error("Failed to load clients.json: {}", e.getMessage());
        }
    }

    public synchronized void save() {
        File dataDir = new File(properties.getDataDir());
        if (!dataDir.exists()) dataDir.mkdirs();
        File file = new File(dataDir, "clients.json");
        try {
            mapper.writerWithDefaultPrettyPrinter().writeValue(file, clients);
        } catch (IOException e) {
            logger.error("Failed to save clients.json: {}", e.getMessage());
        }
    }

    public ClientEntry findByUsername(String username) {
        return clients.get(username);
    }

    public String register(String apiKey, String username) {
        if (clients.containsKey(username)) {
            return "Username already taken";
        }
        String hash = hashKey(apiKey);
        String preview = apiKey.substring(0, Math.min(apiKey.length(), 4)) + "...";
        String now = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        ClientEntry entry = new ClientEntry(hash, preview, username, "ACTIVE", now, now);
        clients.put(username, entry);
        save();
        return null;
    }

    /**
     * Verifies API key for token issuance.
     */
    public ClientEntry verifyForToken(String apiKey, String username) {
        ClientEntry entry = clients.get(username);
        if (entry == null || !"ACTIVE".equals(entry.status)) return null;
        if (!entry.apiKeyHash.equalsIgnoreCase(hashKey(apiKey))) return null;
        return entry;
    }

    public void touchLastSeen(String username) {
        ClientEntry entry = clients.get(username);
        if (entry != null) {
            entry.lastSeen = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            save();
        }
    }

    public void revokeByUsername(String username) {
        ClientEntry entry = clients.get(username);
        if (entry != null) {
            entry.status = "REVOKED";
            save();
        }
    }

    public String hashKey(String key) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    public Map<String, ClientEntry> getAllClients() {
        return clients;
    }
}
