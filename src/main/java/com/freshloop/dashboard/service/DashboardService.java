package com.freshloop.dashboard.service;

import com.freshloop.alert.repository.AlertRepository;
import com.freshloop.analysis.repository.RiskSnapshotRepository;
import com.freshloop.analysis.service.RiskReviewService;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.dashboard.response.DashboardResponse;
import com.freshloop.inventory.repository.InventoryBatchRepository;
import com.freshloop.purchasing.repository.PurchaseOrderRepository;
import com.freshloop.sales.entity.Sale;
import com.freshloop.sales.repository.SaleRepository;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import com.freshloop.waste.entity.WasteEvent;
import com.freshloop.waste.repository.WasteEventRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class DashboardService {
    private final StoreRepository storeRepository;
    private final StoreService storeService;
    private final ProductRepository productRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final SaleRepository saleRepository;
    private final WasteEventRepository wasteEventRepository;
    private final AlertRepository alertRepository;
    private final RiskSnapshotRepository riskSnapshotRepository;
    private final RiskReviewService riskReviewService;
    private final PurchaseOrderRepository purchaseOrders;
    private final Clock clock;

    public DashboardResponse getDashboard(LocalDate requestedFrom, LocalDate requestedTo) {
        var store = storeRepository.findStoreReferenceById(storeService.getStoreId()).orElseThrow(() ->
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORE_UNAVAILABLE", "Initialize the store first."));
        ZoneId zone = ZoneId.of(store.getTimezone());
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
        LocalDate to = requestedTo == null ? today : requestedTo;
        LocalDate from = requestedFrom == null ? to.minusDays(30) : requestedFrom;
        if (from.isAfter(to) || to.isAfter(today) || ChronoUnit.DAYS.between(from, to) > 365) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Choose an inclusive waste date range of at most 366 days ending no later than today.");
        }
        var todayStart = today.atStartOfDay(zone).toInstant();
        var tomorrowStart = today.plusDays(1).atStartOfDay(zone).toInstant();
        var wasteStart = from.atStartOfDay(zone).toInstant();
        var wasteEnd = to.plusDays(1).atStartOfDay(zone).toInstant();
        var storeId = store.getId();
        long saleable = inventoryBatchRepository
                .countByStoreIdAndStatusAndProduct_ActiveTrueAndExpiresOnAfterAndAvailableQuantityGreaterThan(
                        storeId, "ACTIVE", today, 0);
        long nearExpiry = inventoryBatchRepository
                .countByStoreIdAndStatusAndProduct_ActiveTrueAndExpiresOnAfterAndExpiresOnLessThanEqualAndAvailableQuantityGreaterThan(
                        storeId, "ACTIVE", today, today.plusDays(store.getNearExpiryDays()), 0);
        BigDecimal salesValue = saleRepository
                .findAllByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        storeId, todayStart, tomorrowStart).stream().map(Sale::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal wasteCost = wasteEventRepository
                .findAllByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        storeId, wasteStart, wasteEnd).stream().map(WasteEvent::getTotalCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        var analysis = riskReviewService.latest();
        String exposure = null;
        var success = analysis.lastSuccessfulRun();
        if (success != null) {
            var snapshots = riskSnapshotRepository.findAllByStoreIdAndRunIdAndRetailExposureIsNotNull(
                    storeId, success.runId());
            if (!snapshots.isEmpty() || success.batchCount() == 0) {
                exposure = snapshots.stream().map(snapshot -> snapshot.getRetailExposure())
                        .reduce(BigDecimal.ZERO, BigDecimal::add).toPlainString();
            }
        }
        return new DashboardResponse(today, store.getTimezone(),
                productRepository.countByStoreIdAndActiveTrue(storeId), saleable, nearExpiry,
                salesValue.toPlainString(), wasteCost.toPlainString(), from, to,
                alertRepository.countByStoreIdAndConditionActiveTrueAndStatusIn(storeId, List.of("OPEN", "ACKNOWLEDGED")),
                exposure, success == null ? null : success.completedAt(), analysis.freshness(), analysis,
                purchaseOrders.countOpenOrders(storeId), purchaseOrders.countPartiallyReceivedOrders(storeId),
                purchaseOrders.sumOutstandingQuantity(storeId));
    }
}
