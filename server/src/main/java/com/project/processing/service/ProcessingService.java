package com.websocket.processing.service;

import com.websocket.common.event.ProcessingTaskEvent;
import com.websocket.common.event.ProcessingResultEvent;

public interface ProcessingService {
    ProcessingResultEvent process(ProcessingTaskEvent task);
}
