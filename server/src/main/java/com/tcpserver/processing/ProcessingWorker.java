package com.websocket.processing;

import com.websocket.common.event.ImageProcessingCompletedEvent;
import com.websocket.common.event.ImageProcessingRequestedEvent;
import com.websocket.common.messaging.InternalEventBus;
import com.websocket.common.model.ImageTask;
import com.websocket.common.util.ImageFormatUtils;
import com.websocket.storage.service.StorageService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Modular worker that handles image processing requests via events.
 */
@Component
public class ProcessingWorker {

    private static final Logger logger = LoggerFactory.getLogger(ProcessingWorker.class);

    private final InternalEventBus eventBus;
    private final StorageService  storageService;

    public ProcessingWorker(InternalEventBus eventBus, StorageService storageService) {
        this.eventBus       = eventBus;
        this.storageService = storageService;
    }

    @PostConstruct
    public void init() {
        // Subscribe to processing requests
        eventBus.subscribe(ImageProcessingRequestedEvent.class, this::handleProcessingRequest);
        logger.info("ProcessingWorker initialized and subscribed to ImageProcessingRequestedEvent.");
    }

    private void handleProcessingRequest(ImageProcessingRequestedEvent event) {
        ImageTask task = event.getTask();
        logger.info("[Worker] Processing task for client {} (Image #{})", task.clientId, task.imageNumber);

        try {
            // 1. Detect format
            String ext = ImageFormatUtils.getExtension(task.imageData);

            // 2. Store data using storage abstraction
            String savedPath = storageService.store(task.clientId, task.imageNumber, task.imageData, ext);

            if (savedPath != null) {
                logger.debug("[Worker] Image saved to {}", savedPath);
                // 3. Publish completion event
                eventBus.publish(new ImageProcessingCompletedEvent(
                        task.clientId, 
                        task.imageNumber, 
                        true, 
                        "STORED:Image #" + task.imageNumber + " saved to disk"
                ));
            } else {
                eventBus.publish(new ImageProcessingCompletedEvent(
                        task.clientId, 
                        task.imageNumber, 
                        false, 
                        "ERROR:Failed to save image"
                ));
            }
        } catch (Exception e) {
            logger.error("[Worker] Processing failed: {}", e.getMessage());
            eventBus.publish(new ImageProcessingCompletedEvent(
                    task.clientId, 
                    task.imageNumber, 
                    false, 
                    "ERROR:Internal processing error"
            ));
        }
    }
}
