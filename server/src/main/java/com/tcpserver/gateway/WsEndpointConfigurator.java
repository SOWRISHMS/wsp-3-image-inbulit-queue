package com.websocket.gateway;

import com.websocket.auth.service.JwtService;
import io.jsonwebtoken.Claims;
import jakarta.websocket.server.ServerEndpointConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Custom configurator for Wiring Spring beans into JSR-356 WebSocket endpoints.
 */
@Component
public class WsEndpointConfigurator extends ServerEndpointConfig.Configurator implements ApplicationContextAware {

    private static final Logger logger = LoggerFactory.getLogger(WsEndpointConfigurator.class);
    private static volatile ApplicationContext context;

    public static final String PROP_USERNAME  = "ident_user";
    public static final String PROP_CLIENT_ID = "ident_cid";
    public static final String PROP_ORG       = "ident_org";

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        context = applicationContext;
    }

    @Override
    public <T> T getEndpointInstance(Class<T> clazz) throws InstantiationException {
        return context.getBean(clazz);
    }

    @Override
    public void modifyHandshake(ServerEndpointConfig sec,
                                jakarta.websocket.server.HandshakeRequest request,
                                jakarta.websocket.HandshakeResponse response) {
        
        if (context == null) {
            throw new RuntimeException("Server not ready");
        }

        JwtService jwtService = context.getBean(JwtService.class);

        // Extract token to populate session properties
        List<String> authHeaders = request.getHeaders().get("Authorization");
        String token = null;
        if (authHeaders != null) {
            for (String h : authHeaders) {
                if (h != null && h.startsWith("Bearer ")) {
                    token = h.substring(7).trim();
                    break;
                }
            }
        }

        if (token == null) {
            throw new RuntimeException("Unauthorized: Missing token");
        }

        Claims claims = jwtService.parseToken(token);
        if (claims == null) {
            throw new RuntimeException("Unauthorized: Invalid token");
        }

        String username = claims.get("username", String.class);
        String clientId = claims.get("client_id", String.class);
        String org      = claims.get("org",       String.class);

        Map<String, Object> props = sec.getUserProperties();
        props.put(PROP_USERNAME,  username);
        props.put(PROP_CLIENT_ID, clientId != null ? clientId : "");
        props.put(PROP_ORG,       org      != null ? org      : "default");

        logger.info("[Gateway] Session properties populated for user '{}'", username);
    }
}
