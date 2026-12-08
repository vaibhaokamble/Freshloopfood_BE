package com.freshloop.alert.service;

import com.freshloop.alert.entity.Alert;
import com.freshloop.alert.entity.AlertReviewEvent;
import com.freshloop.alert.repository.AlertRepository;
import com.freshloop.alert.repository.AlertReviewEventRepository;
import com.freshloop.analysis.entity.AnalysisRun;
import com.freshloop.analysis.entity.RiskSnapshot;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AlertConditionService {
    private final AlertRepository alertRepository;
    private final AlertReviewEventRepository alertReviewEventRepository;

    public void reconcile(AnalysisRun run, List<RiskSnapshot> snapshots, int nearExpiryDays) {
        var active = alertRepository.findByStoreIdAndConditionActiveTrue(run.getStoreId());
        Set<String> observed = new HashSet<>();
        Instant now = run.getCompletedAt();
        for (RiskSnapshot snapshot : snapshots) {
            for (String type : types(snapshot, nearExpiryDays)) {
                observed.add(snapshot.getBatchId() + ":" + type);
                Alert alert = active.stream().filter(item -> item.getBatchId().equals(snapshot.getBatchId())
                        && item.getType().equals(type)).findFirst().orElse(null);
                if (alert == null) {
                    var previous = alertRepository.findFirstByStoreIdAndBatchIdAndTypeOrderByEpisodeDesc(
                            run.getStoreId(), snapshot.getBatchId(), type);
                    alert = new Alert();
                    alert.setStoreId(run.getStoreId());
                    alert.setBatchId(snapshot.getBatchId());
                    alert.setType(type);
                    alert.setEpisode(previous.map(item -> item.getEpisode() + 1).orElse(1));
                    alert.setStatus("OPEN");
                    alert.setConditionActive(true);
                    alert.setOpenedAt(now);
                    capture(alert, snapshot, run, now);
                    alertRepository.saveAndFlush(alert);
                    record(run.getStoreId(), alert, null, "OPEN", null, null, now, "CONDITION_DETECTED");
                } else {
                    capture(alert, snapshot, run, now);
                    alertRepository.saveAndFlush(alert);
                }
            }
        }
        for (Alert alert : active) {
            if (observed.contains(alert.getBatchId() + ":" + alert.getType())) continue;
            String previousStatus = alert.getStatus();
            alert.setConditionActive(false);
            alert.setLatestRunId(run.getId());
            alert.setVersion(alert.getVersion() + 1);
            if (!"RESOLVED".equals(previousStatus)) {
                alert.setStatus("RESOLVED");
                alert.setResolvedAt(now);
            }
            alertRepository.saveAndFlush(alert);
            record(run.getStoreId(), alert, previousStatus, "RESOLVED", null, null, now, "CONDITION_CLEARED");
        }
    }

    private Set<String> types(RiskSnapshot snapshot, int nearExpiryDays) {
        Set<String> conditions = new HashSet<>();
        if (snapshot.getDaysRemaining() <= 0) conditions.add("DATE_INELIGIBLE");
        else if (snapshot.getDaysRemaining() <= nearExpiryDays) conditions.add("NEAR_EXPIRY");
        if ("BLOCKED".equals(snapshot.getBatchStatus())) conditions.add("BLOCKED_STOCK");
        if ("ELIGIBLE".equals(snapshot.getEligibility())
                && ("HIGH".equals(snapshot.getBand()) || "CRITICAL".equals(snapshot.getBand()))) {
            conditions.add("SURPLUS");
        }
        if (snapshot.isProductActive() && "ELIGIBLE".equals(snapshot.getEligibility()) && snapshot.getReorderPoint() > 0
                && snapshot.getQuantity() <= snapshot.getReorderPoint()) {
            conditions.add("LOW_STOCK");
        }
        return conditions;
    }

    private void capture(Alert alert, RiskSnapshot snapshot, AnalysisRun run, Instant now) {
        alert.setProductName(snapshot.getProductName());
        alert.setSku(snapshot.getSku());
        alert.setBatchCode(snapshot.getBatchCode());
        alert.setExpiresOn(snapshot.getExpiresOn());
        alert.setQuantity(snapshot.getQuantity());
        alert.setRiskBand(snapshot.getBand());
        alert.setLatestRunId(run.getId());
        alert.setLastSeenAt(now);
    }

    public void record(UUID storeId, Alert alert, String fromStatus, String toStatus, String note, UUID actorId,
            Instant now, String reasonCode) {
        var event = new AlertReviewEvent();
        event.setStoreId(storeId);
        event.setAlertId(alert.getId());
        event.setFromStatus(fromStatus);
        event.setToStatus(toStatus);
        event.setNote(note);
        event.setActorId(actorId);
        event.setCreatedAt(now);
        event.setReasonCode(reasonCode);
        alertReviewEventRepository.save(event);
    }
}
