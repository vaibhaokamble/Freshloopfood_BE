package com.freshloop.analysis.service;

import com.freshloop.analysis.entity.AnalysisRun;
import com.freshloop.alert.service.AlertConditionService;
import com.freshloop.analysis.entity.RiskSnapshot;
import com.freshloop.analysis.repository.AnalysisRunRepository;
import com.freshloop.analysis.repository.RiskSnapshotRepository;
import com.freshloop.analysis.response.AnalysisRunResponse;
import com.freshloop.catalog.entity.Product;
import com.freshloop.inventory.entity.InventoryBatch;
import com.freshloop.inventory.repository.InventoryBatchRepository;
import com.freshloop.sales.repository.SaleRepository;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.AuditEvent;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.audit.repository.DevelopmentActorRepository;
import com.freshloop.shared.error.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class AnalysisGenerationService {
    private final StoreService storeService;
    private final StoreRepository storeRepository;
    private final DevelopmentActorRepository developmentActorRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final SaleRepository saleRepository;
    private final AnalysisRunRepository analysisRunRepository;
    private final RiskSnapshotRepository riskSnapshotRepository;
    private final AlertConditionService alertConditionService;
    private final AuditEventRepository auditEventRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Transactional(timeout = 30)
    public AnalysisRunResponse generate(AnalysisRun attempt) {
        return generateInternal(attempt, "MANUAL", false);
    }

    @Transactional(timeout = 30)
    public AnalysisRunResponse generateScheduled(AnalysisRun attempt) {
        return generateInternal(attempt, "SCHEDULED", true);
    }

    private AnalysisRunResponse generateInternal(AnalysisRun attempt, String triggerType, boolean skipCompletedDay) {
        UUID storeId = storeService.getStoreId();
        // Writers lock the actor before the store. Acquiring them in the same order also covers the audit FK.
        var actor = developmentActorRepository.findByStoreIdAndUsername(storeId, "local-development-" + storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ACTOR_UNAVAILABLE",
                        "Initialize the development actor first."));
        var store = storeRepository.findById(storeId).orElseThrow(() ->
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORE_UNAVAILABLE", "Initialize the store first."));
        var zone = ZoneId.of(store.getTimezone());
        var startedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var date = LocalDate.ofInstant(startedAt, zone);
        if (skipCompletedDay && analysisRunRepository.existsByStoreIdAndBusinessDateAndStatus(
                storeId, date, "COMPLETE")) return null;
        attempt.setStoreId(storeId);
        attempt.setTriggeredBy(actor.getId());
        attempt.setTriggerType(triggerType);
        attempt.setInputRevision(store.getInventoryRevision());
        attempt.setStartedAt(startedAt);
        attempt.setBusinessDate(date);
        attempt.setWindowStart(date.minusDays(DemandForecast.WINDOW_DAYS));
        attempt.setWindowEndExclusive(date);
        attempt.setPolicyVersion(DemandForecast.POLICY_VERSION);

        var batches = inventoryBatchRepository.findAllByStoreIdAndAvailableQuantityGreaterThan(
                storeId, 0, Sort.by("productId", "expiresOn", "receivedOn", "id"));
        var salesByProduct = observedSales(attempt, batches, zone);
        attempt.setStatus("COMPLETE");
        attempt.setBatchCount(batches.size());
        // Insert the parent first; its final completion time and all children are visible only at commit.
        attempt.setCompletedAt(startedAt);
        analysisRunRepository.saveAndFlush(attempt);
        var forecasts = new HashMap<UUID, DemandForecast>();
        var snapshots = new ArrayList<RiskSnapshot>();
        for (var batch : batches) {
            Product product = batch.getProduct();
            long salesUnits = salesByProduct.getOrDefault(product.getId(), 0L);
            var forecast = forecasts.computeIfAbsent(product.getId(), unused ->
                    new DemandForecast(date, product.getObservationStartDate(), salesUnits));
            var daysRemaining = Math.toIntExact(ChronoUnit.DAYS.between(date, batch.getExpiresOn()));
            var estimate = forecast.allocate(batch.getAvailableQuantity(), daysRemaining, product.getSellingPrice(),
                    product.isActive(), batch.getStatus());
            var snapshot = snapshot(attempt, batch, salesUnits, daysRemaining, estimate);
            riskSnapshotRepository.save(snapshot);
            snapshots.add(snapshot);
        }
        attempt.setCompletedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        alertConditionService.reconcile(attempt, snapshots, store.getNearExpiryDays());
        var response = AnalysisRunResponse.from(attempt);
        var audit = new AuditEvent();
        audit.setStoreId(storeId);
        audit.setActorId(actor.getId());
        audit.setAction("RUN_ANALYSIS");
        audit.setEntityType("ANALYSIS_RUN");
        audit.setEntityId(attempt.getId());
        audit.setAfterJson(objectMapper.writeValueAsString(response));
        auditEventRepository.save(audit);
        return response;
    }

    private Map<UUID, Long> observedSales(AnalysisRun run, List<InventoryBatch> batches, ZoneId zone) {
        var products = new HashMap<UUID, Product>();
        for (var batch : batches) products.put(batch.getProductId(), batch.getProduct());
        var totals = new HashMap<UUID, Long>();
        if (products.isEmpty()) return totals;
        var sales = saleRepository.findAllByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(run.getStoreId(),
                run.getWindowStart().atStartOfDay(zone).toInstant(), run.getWindowEndExclusive().atStartOfDay(zone).toInstant());
        for (var sale : sales) {
            var product = products.get(sale.getProductId());
            if (product != null && product.getObservationStartDate() != null
                    && !LocalDate.ofInstant(sale.getCreatedAt(), zone).isBefore(product.getObservationStartDate())) {
                totals.merge(product.getId(), sale.getQuantity(), Math::addExact);
            }
        }
        return totals;
    }

    private RiskSnapshot snapshot(AnalysisRun run, InventoryBatch batch, long salesUnits,
            int daysRemaining, DemandForecast.Estimate estimate) {
        var product = batch.getProduct();
        var snapshot = new RiskSnapshot();
        snapshot.setStoreId(run.getStoreId());
        snapshot.setRunId(run.getId());
        snapshot.setBatchId(batch.getId());
        snapshot.setProductId(product.getId());
        snapshot.setProductName(product.getName());
        snapshot.setSku(product.getStockKeepingUnit());
        snapshot.setUnit(product.getUnit());
        snapshot.setProductActive(product.isActive());
        snapshot.setBatchCode(batch.getBatchCode());
        snapshot.setBatchStatus(batch.getStatus());
        snapshot.setReceivedOn(batch.getReceivedOn());
        snapshot.setExpiresOn(batch.getExpiresOn());
        snapshot.setQuantity(batch.getAvailableQuantity());
        snapshot.setDaysRemaining(daysRemaining);
        snapshot.setObservationStartDate(product.getObservationStartDate());
        snapshot.setSalesUnits(salesUnits);
        snapshot.setSellingPrice(product.getSellingPrice());
        snapshot.setObservedDays(estimate.observedDays());
        snapshot.setConfidence(estimate.confidence());
        snapshot.setEligibility(estimate.eligibility());
        snapshot.setReason(estimate.reason());
        snapshot.setBand(estimate.band());
        snapshot.setAverageDailyDemand(estimate.averageDailyDemand());
        snapshot.setPriorExpectedUnits(estimate.priorExpectedUnits());
        snapshot.setExpectedUnits(estimate.expectedUnits());
        snapshot.setSurplusUnits(estimate.surplusUnits());
        snapshot.setRiskPercent(estimate.riskPercent());
        snapshot.setRetailExposure(estimate.retailExposure());
        return snapshot;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 10)
    public void recordFailure(AnalysisRun attempt) {
        // The rolled-back entity may already have an assigned ID. Only copy captured inputs into the new row.
        var failure = new AnalysisRun();
        failure.setStoreId(attempt.getStoreId());
        failure.setTriggeredBy(attempt.getTriggeredBy());
        failure.setTriggerType(attempt.getTriggerType());
        failure.setStartedAt(attempt.getStartedAt());
        failure.setCompletedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        failure.setInputRevision(attempt.getInputRevision());
        failure.setBusinessDate(attempt.getBusinessDate());
        failure.setWindowStart(attempt.getWindowStart());
        failure.setWindowEndExclusive(attempt.getWindowEndExclusive());
        failure.setPolicyVersion(attempt.getPolicyVersion());
        failure.setStatus("FAILED");
        failure.setErrorCode("ANALYSIS_FAILED");
        analysisRunRepository.saveAndFlush(failure);
    }
}
