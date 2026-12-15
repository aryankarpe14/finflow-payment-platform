package com.finflow.common.event;

import java.time.Instant;
import java.util.UUID;

public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        String eventVersion,
        Instant occurredAtUtc,
        String producer,
        String correlationId,
        UUID causationId,
        T payload
) {
    public static <T> EventEnvelope<T> create(
            String eventType,
            String eventVersion,
            String producer,
            String correlationId,
            UUID causationId,
            T payload
    ) {
        UUID id = UUID.randomUUID();
        return new EventEnvelope<>(
                id,
                eventType,
                eventVersion,
                Instant.now(),
                producer,
                correlationId,
                causationId != null ? causationId : id,
                payload
        );
    }
}
