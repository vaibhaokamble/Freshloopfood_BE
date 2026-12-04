package com.freshloop.waste.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "waste_event")
@Getter
@Setter
@NoArgsConstructor
public class WasteEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID storeId;

    @Column(nullable = false)
    private UUID batchId;

    @Column(nullable = false)
    private UUID productId;

    @Column(nullable = false, length = 120)
    private String productName;

    @Column(name = "sku", nullable = false, length = 40)
    private String stockKeepingUnit;

    @Column(nullable = false, length = 30)
    private String unit;

    @Column(nullable = false, length = 80)
    private String batchCode;

    @Column(nullable = false)
    private long quantity;

    @Column(nullable = false, length = 20)
    private String reason;

    @Column(length = 500)
    private String note;

    @Column(name = "unit_cost_snapshot", nullable = false, precision = 14, scale = 2)
    private BigDecimal unitCost;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal totalCost;

    @Column(nullable = false)
    private UUID createdBy;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;
}
