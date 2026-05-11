package com.websocket.gateway.session;

import org.springframework.stereotype.Component;

import com.websocket.gateway.handler.WsClientHandler;
import java.nio.ByteBuffer;

@Component
public class BinaryFrameHandler {
    public void handle(ByteBuffer buffer, WsClientHandler handler){ handler.handleImageFrame(buffer); }
}
