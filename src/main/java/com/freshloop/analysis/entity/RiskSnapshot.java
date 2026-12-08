package com.freshloop.analysis.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "risk_snapshot")
@Getter
@Setter
@NoArgsConstructor
public class RiskSnapshot {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID storeId;
    private UUID runId;
    private UUID batchId;
    private UUID productId;
    private String productName;
    private String sku;
    private String unit;
    private boolean productActive;
    private String batchCode;
    private String batchStatus;
    private LocalDate receivedOn;
    private LocalDate expiresOn;
    private long quantity;
    private long reorderPoint;
    private int daysRemaining;
    private LocalDate observationStartDate;
    private int observedDays;
    private long salesUnits;
    @Column(precision = 14, scale = 2)
    private BigDecimal sellingPrice;
    @Column(precision = 26, scale = 6)
    private BigDecimal averageDailyDemand;
    @Column(precision = 26, scale = 6)
    private BigDecimal priorExpectedUnits;
    @Column(precision = 26, scale = 6)
    private BigDecimal expectedUnits;
    @Column(precision = 26, scale = 6)
    private BigDecimal surplusUnits;
    @Column(precision = 9, scale = 6)
    private BigDecimal riskPercent;
    @Column(precision = 22, scale = 2)
    private BigDecimal retailExposure;
    private String band;
    private String confidence;
    private String eligibility;
    private String reason;
}
