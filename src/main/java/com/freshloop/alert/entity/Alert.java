package com.freshloop.alert.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Alert {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID storeId;
    private UUID batchId;
    private String productName;
    private String sku;
    private String batchCode;
    private LocalDate expiresOn;
    private long quantity;
    private String riskBand;
    private String type;
    private int episode;
    private String status;
    private boolean conditionActive;
    private Instant openedAt;
    private Instant lastSeenAt;
    private Instant resolvedAt;
    private String resolutionNote;
    private UUID latestRunId;
    private long version;
}
