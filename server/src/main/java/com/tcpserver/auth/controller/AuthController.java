package com.websocket.auth.controller;

import com.websocket.auth.service.ClientRegistry;
import com.websocket.auth.service.JwtService;
import com.websocket.common.model.ClientEntry;
import com.websocket.gateway.service.GatewayService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * REST endpoints for client authentication.
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private static final Logger logger = LoggerFactory.getLogger(AuthController.class);
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,32}$");

    private final ClientRegistry clientRegistry;
    private final JwtService     jwtService;
    private final GatewayService gatewayService;

    public AuthController(ClientRegistry clientRegistry,
                          JwtService jwtService,
                          GatewayService gatewayService) {
        this.clientRegistry = clientRegistry;
        this.jwtService     = jwtService;
        this.gatewayService = gatewayService;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> register(@RequestBody Map<String, String> body) {
        String apiKey   = body.getOrDefault("api_key",  "").trim();
        String username = body.getOrDefault("username", "").trim();

        if (!apiKey.startsWith("sk_") || apiKey.length() < 20) {
            return ok(error("Invalid API key format"));
        }

        if (!USERNAME_PATTERN.matcher(username).matches()) {
            return ok(error("Username must be 3–32 characters (alphanumeric + underscore)"));
        }

        String err = clientRegistry.register(apiKey, username);
        if (err != null) {
            return ok(error(err));
        }

        logger.info("[Auth] Registered username '{}'", username);
        return ok(Map.of("status", "ok", "message", "Registered successfully"));
    }

    @PostMapping("/token")
    public ResponseEntity<Map<String, Object>> token(@RequestBody Map<String, String> body) {
        String apiKey   = body.getOrDefault("api_key",  "").trim();
        String username = body.getOrDefault("username", "").trim();

        ClientEntry entry = clientRegistry.verifyForToken(apiKey, username);
        if (entry == null) {
            ClientEntry byUser = clientRegistry.findByUsername(username);
            if (byUser != null && "REVOKED".equals(byUser.status)) {
                return ResponseEntity.ok(Map.of("status", "error", "message", "Access revoked"));
            }
            return ResponseEntity.ok(Map.of("status", "error", "message", "Invalid credentials"));
        }

        String jwt = jwtService.generateToken(username, "default", username);

        logger.info("[Auth] Issued JWT for user '{}'", username);
        return ResponseEntity.ok(Map.of("token", jwt, "status", "ok"));
    }

    private ResponseEntity<Map<String, String>> ok(Map<String, String> body) {
        return ResponseEntity.ok(body);
    }

    private Map<String, String> error(String message) {
        return Map.of("status", "error", "message", message);
    }
}
