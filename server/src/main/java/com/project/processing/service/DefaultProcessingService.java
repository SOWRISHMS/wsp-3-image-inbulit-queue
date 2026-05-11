package com.websocket.processing.service;

import com.websocket.common.event.ProcessingResultEvent;
import com.websocket.common.event.ProcessingTaskEvent;
import com.websocket.storage.service.BinaryStorageService;
import com.websocket.common.util.ImageFormatUtils;
import org.springframework.stereotype.Service;

@Service
public class DefaultProcessingService implements ProcessingService {
    private final BinaryStorageService storageService;

    public DefaultProcessingService(BinaryStorageService storageService) {
        this.storageService = storageService;
    }

    @Override
    public ProcessingResultEvent process(ProcessingTaskEvent task) {
        try {
            String ext = ImageFormatUtils.getExtension(task.payload());
            String path = storageService.persist(task.clientId(), task.imageNumber(), task.payload(), ext);
            if (path == null) {
                return new ProcessingResultEvent(task.clientId(), task.imageNumber(), false, "ERROR:Failed to save image");
            }
            return new ProcessingResultEvent(task.clientId(), task.imageNumber(), true, "STORED:Image #" + task.imageNumber() + " saved to disk");
        } catch (Exception ex) {
            return new ProcessingResultEvent(task.clientId(), task.imageNumber(), false, "ERROR:Internal processing error");
        }
    }
}
