# Modular Service-Oriented Refactor (Lightweight)

## Module boundaries
- `com.project.auth` - authentication and JWT concerns.
- `com.project.gateway` - websocket lifecycle, protocol handling, ACK/heartbeat, session orchestration.
- `com.project.processing` - async task consumers + image/binary processing logic.
- `com.project.storage` - persistence interfaces and adapters.
- `com.project.admin` - operational/admin endpoints and management logic.
- `com.project.common` - DTOs, event contracts, queue abstractions, protocol primitives.

## Event flow
```mermaid
flowchart LR
    C[WebSocket Client] --> G[websocket-gateway]
    G -->|publish ProcessingTaskEvent| Q[(TaskQueue)]
    Q --> W[processing-worker]
    W --> S[storage-service]
    W -->|publish ImageProcessingCompletedEvent| G
    G -->|IMAGE_RESULT/ERROR| C
```

## Communication strategy
- Primary path uses internal queue (`TaskQueue`) for decoupled task handoff and natural backpressure.
- Queue can be swapped with RabbitMQ by implementing `TaskQueue` and `ProcessingTaskPublisher` without protocol changes.
- Result fanout remains event-driven via existing internal event bus for minimal migration risk.

## Threading and shutdown
- Gateway stays non-blocking for incoming websocket frames.
- Processing uses worker pool consuming queue tasks asynchronously.
- `@PreDestroy` in consumer stops workers and interrupts blocked queue waits for clean shutdown.

## Migration strategy
1. Introduce shared event DTOs and queue interfaces.
2. Route websocket image frames to queue-backed publisher.
3. Move processing into dedicated queue consumer + processing service interface.
4. Keep storage behind interface adapter, preserving current file-system implementation.
5. Incrementally migrate admin/auth packages to `com.project.*` without protocol breakage.

## Why this improves isolation
- Gateway no longer calls processing logic directly.
- Processing can scale by increasing workers or replacing queue implementation.
- Storage changes do not affect gateway/processing modules due to interface boundaries.
