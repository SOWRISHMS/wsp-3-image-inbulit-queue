package com.websocket.gateway.session;

import org.springframework.stereotype.Component;

import com.websocket.gateway.handler.WsClientHandler;

@Component
public class AckManager {
    public void ack(WsClientHandler handler, int imageNumber) { handler.sendMessage("ACK:" + imageNumber); }
    public void nack(WsClientHandler handler, int imageNumber) { handler.sendMessage("NACK:" + imageNumber); }
}
