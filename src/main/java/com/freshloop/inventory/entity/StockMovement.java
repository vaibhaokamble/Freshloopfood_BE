package com.freshloop.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

@Entity
@Table(name = "stock_movement")
@Getter
@Setter
@NoArgsConstructor
public class StockMovement {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID storeId;

    @Column(nullable = false)
    private UUID batchId;

    @Column(nullable = false)
    private long delta;

    @Column(nullable = false, length = 16)
    private String type;

    private UUID receiptId;

    private UUID saleId;

    private UUID wasteEventId;
    private UUID stockCountId;

    private UUID supplierReturnId;

    @Column(nullable = false)
    private UUID actorId;

    @Generated
    private Instant createdAt;

}
