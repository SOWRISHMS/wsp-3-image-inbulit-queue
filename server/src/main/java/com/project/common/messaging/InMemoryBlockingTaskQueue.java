package com.websocket.common.messaging;

import com.websocket.common.event.ProcessingTaskEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

@Component
public class InMemoryBlockingTaskQueue implements TaskQueue {
    private final LinkedBlockingQueue<ProcessingTaskEvent> queue;
    private final int capacity;

    public InMemoryBlockingTaskQueue(@Value("${internal.queue.capacity:1000}") int capacity) {
        this.capacity = capacity;
        this.queue = new LinkedBlockingQueue<>(capacity);
    }

    @Override
    public boolean offer(ProcessingTaskEvent event, java.time.Duration timeout) throws InterruptedException {
        return queue.offer(event, timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public ProcessingTaskEvent take() throws InterruptedException { return queue.take(); }

    @Override
    public int size() { return queue.size(); }

    @Override
    public int capacity() { return capacity; }

    @Override
    public List<ProcessingTaskEvent> drain(int maxElements) {
        List<ProcessingTaskEvent> drained = new ArrayList<>(Math.max(0, maxElements));
        queue.drainTo(drained, maxElements);
        return drained;
    }
}
