package com.websocket.processing.config;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public class WorkerThreadFactory implements ThreadFactory {
    private final AtomicInteger idx = new AtomicInteger(1);
    public Thread newThread(Runnable r) {
        Thread t = new Thread(r, "processing-worker-" + idx.getAndIncrement());
        t.setDaemon(false);
        return t;
    }
}
