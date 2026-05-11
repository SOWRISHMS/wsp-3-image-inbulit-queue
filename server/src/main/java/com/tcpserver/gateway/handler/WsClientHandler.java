package com.websocket.gateway.handler;

import com.websocket.auth.service.ClientRegistry;
import com.websocket.common.event.ProcessingTaskEvent;
import com.websocket.gateway.event.ProcessingTaskPublisher;
import com.websocket.gateway.session.FrameRouter;
import com.websocket.monitoring.InternalMetricsService;
import com.websocket.gateway.WsEndpointConfigurator;
import com.websocket.gateway.service.SessionManager;
import jakarta.websocket.*;
import jakarta.websocket.server.ServerEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.CRC32;

/**
 * WebSocket handler that manages a single client session.
 * Decoupled from business logic using EventBus.
 */
@Component
@Scope("prototype")
@ServerEndpoint(value = "/ws", configurator = WsEndpointConfigurator.class)
public class WsClientHandler {

    private static final Logger logger = LoggerFactory.getLogger(WsClientHandler.class);

    @Autowired private SessionManager  sessionManager;
    @Autowired private ClientRegistry  clientRegistry;
    @Autowired private ProcessingTaskPublisher taskPublisher;
    @Autowired private FrameRouter frameRouter;
    @Autowired private InternalMetricsService metricsService;

    private static final int IMAGE_NUMBER_BYTES     = 4;
    private static final int DEFAULT_ACK_DELAY_SECONDS = 10;

    public  volatile int        clientId;
    public  volatile String     username;
    public  volatile String     ipAddress;
    public  final AtomicBoolean paused      = new AtomicBoolean(false);
    public  final LocalDateTime connectedAt = LocalDateTime.now();
    private final AtomicBoolean connected   = new AtomicBoolean(false);
    private volatile Session    session;

    private final ScheduledExecutorService messageScheduler = Executors.newSingleThreadScheduledExecutor();
    private final List<String> activityLog    = Collections.synchronizedList(new LinkedList<>());
    private final List<String> storedMessages = Collections.synchronizedList(new LinkedList<>());

    @OnOpen
    public void onOpen(Session session) {
        this.session = session;
        this.connected.set(true);
        
        java.util.Map<String, Object> props = session.getUserProperties();
        this.username = (String) props.get(WsEndpointConfigurator.PROP_USERNAME);
        this.clientId = sessionManager.register(this);
        metricsService.recordSessionCount(sessionManager.getAllActiveClients().size());

        this.ipAddress = extractRemoteAddr(session);
        clientRegistry.touchLastSeen(username);

        logClientActivity("Connected from IP " + this.ipAddress + " as '" + this.username + "'");
        sendMessage("ID:" + clientId);
        sendMessage("WELCOME:Welcome back, " + username + "! You are authenticated.");
        
        // Session expiry timer
        messageScheduler.schedule(() -> {
            if (session.isOpen()) {
                sendMessage("SESSION_EXPIRED");
                disconnect("session expired");
            }
        }, 60, TimeUnit.SECONDS);
    }

    @OnMessage
    public void onMessage(ByteBuffer buf, Session session) {
        if (!connected.get()) return;
        if (buf.remaining() < 5) return;

        frameRouter.route(buf, this);
    }

    public void handleImageFrame(ByteBuffer buf) {
        int imageNumber = buf.getInt();
        int dataLength  = buf.getInt();
        long receivedCrc = buf.getInt() & 0xFFFFFFFFL;

        byte[] imageData = new byte[dataLength];
        buf.get(imageData);

        CRC32 crc = new CRC32();
        crc.update(imageData);
        if (crc.getValue() != receivedCrc) {
            sendMessage("NACK:" + imageNumber);
            return;
        }

        sendMessage("ACK:" + imageNumber);
        
        boolean accepted = taskPublisher.publish(new ProcessingTaskEvent(clientId, imageNumber, imageData, "application/octet-stream", System.currentTimeMillis()));
        if (!accepted) {
            sendMessage("ERROR:QUEUE_FULL:" + imageNumber);
        }
    }

    public void handleTextCommand(String message) {
        if ("BYE".equalsIgnoreCase(message)) {
            sendMessage("BYE:Goodbye!");
            disconnect("client exit");
        } else if ("PAUSE".equalsIgnoreCase(message)) {
            paused.set(true);
            sendMessage("PAUSED:Output paused.");
        } else if ("RESUME".equalsIgnoreCase(message)) {
            paused.set(false);
            sendMessage("RESUMED:Output resumed.");
            flushStoredMessages();
        } else if (message.startsWith("LOG")) {
            sendMessage("LOG_REPLY:" + String.join("\n", activityLog));
        } else if (message.startsWith("MSG:")) {
            sendMessage(message + " back from server");
        } else if (message.startsWith("MSGD:")) {
            String content = message.substring(5);
            messageScheduler.schedule(() -> sendMessage("MSGD_REPLY:" + content), 10, TimeUnit.SECONDS);
        }
    }

    public synchronized void sendMessage(String msg) {
        if (!connected.get()) return;
        if (paused.get() && !isAllowedInPausedState(msg)) {
            storedMessages.add(msg);
            return;
        }
        try {
            byte[] payload = msg.getBytes(StandardCharsets.UTF_8);
            ByteBuffer frame = ByteBuffer.allocate(5 + payload.length);
            frame.put((byte) 0x01);
            frame.putInt(payload.length);
            frame.put(payload);
            frame.flip();
            session.getBasicRemote().sendBinary(frame);
            logClientActivity("Sent: " + msg);
        } catch (IOException e) {
            logger.error("Failed to send message: {}", e.getMessage());
        }
    }

    private boolean isAllowedInPausedState(String msg) {
        return msg.startsWith("KICKED:") || msg.startsWith("PAUSED:") || msg.startsWith("RESUMED:") 
                || msg.startsWith("ERROR:") || msg.startsWith("IMAGE_RESULT:") || msg.startsWith("SESSION_EXPIRED")
                || msg.startsWith("BYE:");
    }

    private void flushStoredMessages() {
        synchronized (storedMessages) {
            for (String msg : storedMessages) sendMessage(msg);
            storedMessages.clear();
        }
    }

    public void disconnect(String reason) {
        if (!connected.compareAndSet(true, false)) return;
        try {
            if (session.isOpen()) session.close(new CloseReason(CloseReason.CloseCodes.NORMAL_CLOSURE, reason));
        } catch (IOException ignored) {}
        sessionManager.remove(clientId);
        metricsService.recordSessionCount(sessionManager.getAllActiveClients().size());
        messageScheduler.shutdownNow();
        logger.info("Client {} disconnected: {}", clientId, reason);
    }

    @OnClose
    public void onClose(Session session, CloseReason reason) {
        disconnect(reason.getReasonPhrase());
    }

    @OnError
    public void onError(Session session, Throwable thr) {
        logger.error("WebSocket Error for client {}: {}", clientId, thr.getMessage());
        disconnect("error: " + thr.getMessage());
    }

    private void logClientActivity(String entry) {
        activityLog.add("[" + LocalDateTime.now() + "] " + entry);
        if (activityLog.size() > 50) activityLog.remove(0);
    }

    private String extractRemoteAddr(Session session) {
        return (String) session.getUserProperties().get("jakarta.websocket.endpoint.remoteAddress");
    }

    public boolean isConnected() { return connected.get(); }
}
