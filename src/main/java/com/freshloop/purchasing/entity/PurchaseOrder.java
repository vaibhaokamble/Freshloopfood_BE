package com.freshloop.purchasing.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class PurchaseOrder {
    @Id private UUID id = UUID.randomUUID();
    private UUID storeId;
    @Column(length = 80) private String reference;
    private UUID productId;
    private UUID supplierId;
    @Column(length = 120) private String productName;
    @Column(length = 40) private String sku;
    @Column(length = 30) private String unit;
    @Column(length = 120) private String supplierName;
    private long orderedQuantity;
    private long receivedQuantity;
    private long cancelledQuantity;
    @Column(length = 500) private String cancellationReason;
    private UUID cancelledBy;
    private Instant cancelledAt;
    private UUID createdBy;
    private Instant createdAt;
    @Version private long version;
}
