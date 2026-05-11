package com.websocket.processing.dispatch;

import com.websocket.common.event.ProcessingTaskEvent;
import com.websocket.common.messaging.TaskQueue;
import com.websocket.monitoring.InternalMetricsService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class ProcessingTaskDispatcher {
    private static final Logger log = LoggerFactory.getLogger(ProcessingTaskDispatcher.class);
    private final TaskQueue queue;
    private final ExecutorService processingExecutor;
    private final com.websocket.processing.service.ProcessingService service;
    private final com.websocket.common.messaging.InternalEventBus eventBus;
    private final InternalMetricsService metrics;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final int workers;

    public ProcessingTaskDispatcher(TaskQueue queue,
                                    @Qualifier("processingExecutor") ExecutorService processingExecutor,
                                    com.websocket.processing.service.ProcessingService service,
                                    com.websocket.common.messaging.InternalEventBus eventBus,
                                    InternalMetricsService metrics,
                                    @Value("${internal.processing.workers:4}") int workers) {
        this.queue = queue; this.processingExecutor = processingExecutor; this.service = service; this.eventBus = eventBus; this.metrics = metrics; this.workers = workers;
    }
    @PostConstruct void start(){ for(int i=0;i<workers;i++) processingExecutor.submit(this::runLoop); }
    private void runLoop(){ while(running.get()){ try{ ProcessingTaskEvent task=queue.take(); long st=System.currentTimeMillis();
        var result=service.process(task); metrics.recordProcessingLatency(System.currentTimeMillis()-st);
        eventBus.publish(new com.websocket.common.event.ImageProcessingCompletedEvent(result.clientId(),result.imageNumber(),result.success(),result.message()));
    } catch (InterruptedException e){ Thread.currentThread().interrupt(); return; } catch (Exception ex){ log.error("processing failed", ex);} } }
    @PreDestroy void shutdown(){ running.set(false); processingExecutor.shutdown(); }
}
