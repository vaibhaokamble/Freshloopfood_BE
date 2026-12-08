package com.freshloop.inventory.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class StockCount {
    @Id private UUID id = UUID.randomUUID();
    private UUID storeId;
    private UUID batchId;
    private long previousQuantity;
    private long countedQuantity;
    private long delta;
    @jakarta.persistence.Column(length = 500)
    private String reason;
    private UUID actorId;
    private Instant createdAt;
    private long batchVersion;
}
