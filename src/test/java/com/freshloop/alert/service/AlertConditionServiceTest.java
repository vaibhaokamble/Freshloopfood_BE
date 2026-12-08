package com.freshloop.alert.service;

import com.freshloop.alert.entity.Alert;
import com.freshloop.alert.repository.AlertRepository;
import com.freshloop.alert.repository.AlertReviewEventRepository;
import com.freshloop.analysis.entity.AnalysisRun;
import com.freshloop.analysis.entity.RiskSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AlertConditionServiceTest {
    final AlertRepository alerts = mock(AlertRepository.class);
    final AlertReviewEventRepository events = mock(AlertReviewEventRepository.class);
    final AlertConditionService service = new AlertConditionService(alerts, events);
    final UUID storeId = UUID.randomUUID(), batchId = UUID.randomUUID(), runId = UUID.randomUUID();

    @Test void lowStockOpensAReviewableAlertAtTheConfiguredReorderPoint() {
        when(alerts.findByStoreIdAndConditionActiveTrue(storeId)).thenReturn(List.of());
        when(alerts.findFirstByStoreIdAndBatchIdAndTypeOrderByEpisodeDesc(eq(storeId), eq(batchId), anyString()))
                .thenReturn(Optional.empty());
        var run = run();
        var snapshot = snapshot(5, 5, true);
        service.reconcile(run, List.of(snapshot), 3);
        var saved = org.mockito.ArgumentCaptor.forClass(Alert.class);
        verify(alerts, atLeastOnce()).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues().stream().map(Alert::getType)).contains("LOW_STOCK");
    }

    @Test void stockAboveReorderPointDoesNotOpenLowStockAlert() {
        when(alerts.findByStoreIdAndConditionActiveTrue(storeId)).thenReturn(List.of());
        when(alerts.findFirstByStoreIdAndBatchIdAndTypeOrderByEpisodeDesc(eq(storeId), eq(batchId), anyString()))
                .thenReturn(Optional.empty());
        service.reconcile(run(), List.of(snapshot(6, 5, true)), 3);
        verify(alerts, never()).saveAndFlush(any());
        verifyNoInteractions(events);
    }

    private AnalysisRun run() {
        var run = new AnalysisRun(); run.setId(runId); run.setStoreId(storeId); run.setCompletedAt(Instant.now()); return run;
    }

    private RiskSnapshot snapshot(long quantity, long reorderPoint, boolean active) {
        var snapshot = new RiskSnapshot();
        snapshot.setBatchId(batchId); snapshot.setProductId(UUID.randomUUID()); snapshot.setProductName("Milk");
        snapshot.setSku("MILK"); snapshot.setBatchCode("MILK-A"); snapshot.setQuantity(quantity);
        snapshot.setReorderPoint(reorderPoint); snapshot.setProductActive(active); snapshot.setEligibility("ELIGIBLE");
        snapshot.setDaysRemaining(10); snapshot.setBand("LOW"); return snapshot;
    }
}
