package com.freshloop.analysis.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "analysis_run")
@Getter
@Setter
@NoArgsConstructor
public class AnalysisRun {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(insertable = false, updatable = false)
    private Long attemptOrder;

    private UUID storeId;
    private UUID triggeredBy;
    private String triggerType;
    private String status;
    private LocalDate businessDate;
    private long inputRevision;
    private Instant startedAt;
    private Instant completedAt;
    private LocalDate windowStart;
    private LocalDate windowEndExclusive;
    private String policyVersion;
    private int batchCount;
    private String errorCode;
}
