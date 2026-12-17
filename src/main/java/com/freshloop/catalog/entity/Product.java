package com.freshloop.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID storeId;

    @Column(name = "sku", nullable = false, updatable = false, length = 40)
    private String stockKeepingUnit;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 30)
    private String unit;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal sellingPrice;

    private boolean active = true;

    @Column(nullable = false)
    private long reorderPoint;

    private UUID preferredSupplierId;

    @Column(nullable = false)
    private long defaultOrderQuantity = 1;

    @Column(nullable = false)
    private long imageVersion;

    @Version
    private long version;

    private LocalDate observationStartDate;

    @Generated
    private Instant createdAt;

    @Generated
    private Instant updatedAt;

}
