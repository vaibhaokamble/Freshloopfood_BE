package com.freshloop.inventory.entity;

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
import org.hibernate.annotations.Generated;

@Entity
@Table(name = "supplier_return")
@Getter
@Setter
@NoArgsConstructor
public class SupplierReturn {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID storeId;
    @Column(nullable = false)
    private UUID batchId;
    @Column(nullable = false)
    private UUID receiptId;
    @Column(nullable = false)
    private UUID supplierId;
    private UUID purchaseOrderId;
    @Column(nullable = false)
    private long quantity;
    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal unitCost;
    @Column(nullable = false, length = 500)
    private String reason;
    @Column(nullable = false)
    private UUID createdBy;
    @Generated
    private Instant createdAt;
    private long batchVersion;
}
