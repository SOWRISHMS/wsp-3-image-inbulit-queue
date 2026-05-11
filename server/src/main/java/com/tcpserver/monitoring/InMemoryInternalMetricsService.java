package com.websocket.monitoring;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class InMemoryInternalMetricsService implements InternalMetricsService {
    private static final Logger log = LoggerFactory.getLogger(InMemoryInternalMetricsService.class);
    private final AtomicLong enqueued = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong processedLatency = new AtomicLong();
    private final AtomicLong processedCount = new AtomicLong();
    private final AtomicInteger sessions = new AtomicInteger();

    public void recordEnqueued(){ enqueued.incrementAndGet(); }
    public void recordDropped(){ dropped.incrementAndGet(); }
    public void recordProcessingLatency(long millis){ processedLatency.addAndGet(millis); processedCount.incrementAndGet(); }
    public void recordSessionCount(int count){ sessions.set(count); }

    @Scheduled(fixedDelayString = "${internal.metrics.log-interval-ms:30000}")
    void logSnapshot() {
        long c = processedCount.get();
        long avg = c == 0 ? 0 : processedLatency.get() / c;
        log.info("metrics enqueued={} dropped={} sessions={} avgLatencyMs={}", enqueued.get(), dropped.get(), sessions.get(), avg);
    }
}
