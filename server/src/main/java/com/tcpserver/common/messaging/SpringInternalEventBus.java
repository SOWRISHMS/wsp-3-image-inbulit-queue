package com.websocket.common.messaging;

import com.websocket.common.event.BaseEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Lightweight implementation of InternalEventBus using a mix of Spring ApplicationEvents
 * and custom consumer registration.
 */
@Component
public class SpringInternalEventBus implements InternalEventBus {

    private static final Logger logger = LoggerFactory.getLogger(SpringInternalEventBus.class);
    private final ApplicationEventPublisher publisher;
    private final Map<Class<?>, java.util.List<Consumer<BaseEvent>>> subscribers = new ConcurrentHashMap<>();

    public SpringInternalEventBus(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void publish(BaseEvent event) {
        logger.debug("[EventBus] Publishing: {}", event.getClass().getSimpleName());
        publisher.publishEvent(event);
        
        // Also notify custom subscribers
        java.util.List<Consumer<BaseEvent>> handlers = subscribers.get(event.getClass());
        if (handlers != null) {
            for (Consumer<BaseEvent> handler : handlers) {
                try {
                    handler.accept(event);
                } catch (Exception e) {
                    logger.error("Error in event handler: {}", e.getMessage());
                }
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BaseEvent> void subscribe(Class<T> eventType, Consumer<T> handler) {
        subscribers.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>())
                .add((Consumer<BaseEvent>) handler);
    }
}
