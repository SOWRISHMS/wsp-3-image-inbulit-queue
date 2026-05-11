package com.websocket.common.messaging;

import com.websocket.common.event.BaseEvent;
import java.util.function.Consumer;

/**
 * Interface for decoupled module communication.
 */
public interface InternalEventBus {
    /**
     * Publish an event to all subscribers.
     */
    void publish(BaseEvent event);

    /**
     * Subscribe to a specific event type.
     */
    <T extends BaseEvent> void subscribe(Class<T> eventType, Consumer<T> handler);
}
