package com.freshloop.catalog;

import jakarta.persistence.*;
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

    @Column(nullable = false, updatable = false, length = 40)
    private String sku;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 30)
    private String unit;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal sellingPrice;

    private boolean active = true;

    @Version
    private long version;

    protected Product() {}

    public Product(long storeId, String sku, String name, String unit, BigDecimal sellingPrice) {
        this.storeId = storeId;
        this.sku = sku.strip().toUpperCase(Locale.ROOT);
        this.name = name.strip();
        this.unit = unit.strip();
        this.sellingPrice = sellingPrice.setScale(2, RoundingMode.UNNECESSARY);
    }

    public Long getId() { return id; }
    public String getSku() { return sku; }
    public String getName() { return name; }
    public String getUnit() { return unit; }
    public BigDecimal getSellingPrice() { return sellingPrice; }
    public boolean isActive() { return active; }
}
