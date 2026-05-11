package com.websocket.gateway;

import com.websocket.auth.service.ClientRegistry;
import com.websocket.auth.service.JwtService;
import com.websocket.common.model.ClientEntry;
import com.websocket.gateway.service.GatewayService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Robust authentication filter for WebSocket upgrade requests.
 */
@Component
@Order(1)
public class WsHandshakeFilter implements Filter {

    private static final Logger logger = LoggerFactory.getLogger(WsHandshakeFilter.class);

    private final JwtService     jwtService;
    private final ClientRegistry clientRegistry;
    private final GatewayService gatewayService;

    public WsHandshakeFilter(JwtService jwtService, ClientRegistry clientRegistry, GatewayService gatewayService) {
        this.jwtService     = jwtService;
        this.clientRegistry = clientRegistry;
        this.gatewayService = gatewayService;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        
        HttpServletRequest  req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;

        // Only intercept WebSocket upgrade requests to /ws
        String upgrade = req.getHeader("Upgrade");
        if (!"/ws".equals(req.getServletPath()) || !"websocket".equalsIgnoreCase(upgrade)) {
            chain.doFilter(request, response);
            return;
        }

        // --- Extract Bearer token ---
        String authHeader = req.getHeader("Authorization");
        String token = null;
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            token = authHeader.substring(7).trim();
        }

        if (token == null || token.isBlank()) {
            logger.warn("[Auth] Rejecting upgrade: Missing Authorization header");
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Missing Authorization header");
            return;
        }

        // --- Verify JWT ---
        Claims claims = jwtService.parseToken(token);
        if (claims == null) {
            logger.warn("[Auth] Rejecting upgrade: Invalid or expired JWT");
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired token");
            return;
        }

        String username = claims.get("username", String.class);
        if (username == null || username.isBlank()) {
            logger.warn("[Auth] Rejecting upgrade: JWT missing username");
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "JWT missing username");
            return;
        }

        // --- Verify ACTIVE status ---
        ClientEntry entry = clientRegistry.findByUsername(username);
        if (entry == null || !"ACTIVE".equals(entry.status)) {
            logger.warn("[Auth] Rejecting upgrade: Username '{}' not ACTIVE", username);
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Access revoked or not registered");
            return;
        }

        // --- Enforce uniqueness ---
        if (gatewayService.isUsernameConnected(username)) {
            logger.warn("[Auth] Rejecting upgrade: Username '{}' already connected", username);
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "USERNAME_TAKEN");
            return;
        }

        chain.doFilter(request, response);
    }
}
