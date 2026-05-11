package com.websocket.gateway.event;

import com.websocket.common.event.ProcessingTaskEvent;

public interface ProcessingTaskPublisher {
    boolean publish(ProcessingTaskEvent event);
}
