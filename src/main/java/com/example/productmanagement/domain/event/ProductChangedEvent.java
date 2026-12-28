package com.example.productmanagement.domain.event;

import java.time.Instant;

public record ProductChangedEvent(String productId, EventType type, Instant occurredAt) {

    public enum EventType {
        CREATED,
        UPDATED,
        DELETED
    }
}
