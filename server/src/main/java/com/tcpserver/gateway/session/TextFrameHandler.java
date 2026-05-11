package com.websocket.gateway.session;

import org.springframework.stereotype.Component;

import com.websocket.gateway.handler.WsClientHandler;

@Component
public class TextFrameHandler {
    public void handle(String message, WsClientHandler h) { h.handleTextCommand(message); }
}
