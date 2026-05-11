package com.websocket.common.messaging;

import com.websocket.common.event.ProcessingTaskEvent;

import java.time.Duration;
import java.util.List;

public interface TaskQueue {
    boolean offer(ProcessingTaskEvent event, Duration timeout) throws InterruptedException;
    ProcessingTaskEvent take() throws InterruptedException;
    int size();
    int capacity();
    List<ProcessingTaskEvent> drain(int maxElements);
}
