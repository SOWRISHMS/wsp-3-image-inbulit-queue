package com.websocket.processing.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.*;

@Configuration
public class ProcessingExecutorConfig {
    @Bean(name = "processingExecutor")
    public ThreadPoolExecutor processingExecutor(
            @Value("${internal.processing.workers:4}") int workers,
            @Value("${internal.processing.executor-queue:200}") int queueSize) {
        return new ThreadPoolExecutor(
                workers, workers, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueSize),
                new WorkerThreadFactory(),
                new ThreadPoolExecutor.CallerRunsPolicy());
    }
}
