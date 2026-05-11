package com.websocket.common.event;

public record ProcessingTaskEvent(int clientId, int imageNumber, byte[] payload, String contentType, long createdAtEpochMs) {}
