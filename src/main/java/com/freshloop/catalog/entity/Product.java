package com.freshloop.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.Generated;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

@Entity
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(name = "sku", nullable = false, updatable = false, length = 40)
    private String stockKeepingUnit;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 30)
    private String unit;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal sellingPrice;

    private boolean active = true;

    @Version
    private long version;

    private LocalDate observationStartDate;

    @Generated
    private Instant createdAt;

    @Generated
    private Instant updatedAt;

    protected Product() {}

    public Product(long storeId, String stockKeepingUnit, String name, String unit, BigDecimal sellingPrice) {
        this.storeId = storeId;
        this.stockKeepingUnit = stockKeepingUnit.strip().toUpperCase(Locale.ROOT);
        this.name = name.strip();
        this.unit = unit.strip();
        this.sellingPrice = sellingPrice.setScale(2, RoundingMode.UNNECESSARY);
    }

    public Long getId() { return id; }
    public String getStockKeepingUnit() { return stockKeepingUnit; }
    public String getName() { return name; }
    public String getUnit() { return unit; }
    public BigDecimal getSellingPrice() { return sellingPrice; }
    public boolean isActive() { return active; }
    public long getVersion() { return version; }
    public LocalDate getObservationStartDate() { return observationStartDate; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
