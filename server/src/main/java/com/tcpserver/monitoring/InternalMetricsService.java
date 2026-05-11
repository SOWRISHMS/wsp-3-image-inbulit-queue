package com.websocket.monitoring;

public interface InternalMetricsService {
    void recordEnqueued();
    void recordDropped();
    void recordProcessingLatency(long millis);
    void recordSessionCount(int count);
}
