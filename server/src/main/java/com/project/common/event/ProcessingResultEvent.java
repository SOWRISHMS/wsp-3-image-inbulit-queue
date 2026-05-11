package com.websocket.common.event;

public record ProcessingResultEvent(int clientId, int imageNumber, boolean success, String message) {}
