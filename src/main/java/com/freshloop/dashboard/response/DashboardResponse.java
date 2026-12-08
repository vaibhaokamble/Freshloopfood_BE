package com.freshloop.dashboard.response;

import com.freshloop.analysis.response.AnalysisMetadata;
import java.time.Instant;
import java.time.LocalDate;

public record DashboardResponse(LocalDate businessDate, String timezone, long activeProducts,
        long saleableBatches, long nearExpiryBatches, String todaySalesValue, String wasteCostValue,
        LocalDate wasteDateFrom, LocalDate wasteDateTo, long unresolvedAlerts, String retailExposure,
        Instant exposureGeneratedAt, String exposureFreshness, AnalysisMetadata lastAnalysis,
        long openPurchaseOrders, long partiallyReceivedPurchaseOrders, long outstandingPurchaseOrderQuantity) {
}
