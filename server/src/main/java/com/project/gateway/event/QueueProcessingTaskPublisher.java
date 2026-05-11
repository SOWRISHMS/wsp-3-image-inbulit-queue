package com.websocket.gateway.event;

import com.websocket.common.event.ProcessingTaskEvent;
import com.websocket.common.exception.QueueFullException;
import com.websocket.common.messaging.TaskQueue;
import com.websocket.monitoring.InternalMetricsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class QueueProcessingTaskPublisher implements ProcessingTaskPublisher {
    private static final Logger log = LoggerFactory.getLogger(QueueProcessingTaskPublisher.class);
    private final TaskQueue taskQueue;
    private final Duration offerTimeout;
    private final InternalMetricsService metrics;

    public QueueProcessingTaskPublisher(TaskQueue taskQueue,
                                        InternalMetricsService metrics,
                                        @Value("${internal.queue.offer-timeout-ms:100}") long offerTimeoutMs) {
        this.taskQueue = taskQueue; this.metrics = metrics; this.offerTimeout = Duration.ofMillis(offerTimeoutMs);
    }

    @Override
    public boolean publish(ProcessingTaskEvent event) {
        try {
            boolean accepted = taskQueue.offer(event, offerTimeout);
            if (!accepted) {
                metrics.recordDropped();
                log.warn("backpressure queue full size={} capacity={}", taskQueue.size(), taskQueue.capacity());
                throw new QueueFullException("Processing queue is full");
            }
            metrics.recordEnqueued();
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
