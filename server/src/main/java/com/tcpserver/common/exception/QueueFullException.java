package com.websocket.common.exception;

public class QueueFullException extends RuntimeException {
    public QueueFullException(String message) { super(message); }
}
