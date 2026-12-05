package com.freshloop.alert.service;

import com.freshloop.alert.entity.Alert;
import com.freshloop.alert.repository.AlertRepository;
import com.freshloop.alert.repository.AlertReviewEventRepository;
import com.freshloop.alert.request.ReviewAlertRequest;
import com.freshloop.alert.response.AlertPageResponse;
import com.freshloop.alert.response.AlertResponse;
import com.freshloop.alert.response.AlertReviewHistoryResponse;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.repository.DevelopmentActorRepository;
import com.freshloop.shared.error.ApiException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AlertReviewService {
    private static final Set<String> TYPES = Set.of("NEAR_EXPIRY", "DATE_INELIGIBLE", "BLOCKED_STOCK", "SURPLUS");
    private static final Set<String> STATUSES = Set.of("OPEN", "ACKNOWLEDGED", "RESOLVED");
    private final StoreService storeService;
    private final DevelopmentActorRepository developmentActorRepository;
    private final AlertRepository alertRepository;
    private final AlertReviewEventRepository alertReviewEventRepository;
    private final AlertConditionService alertConditionService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public AlertPageResponse list(UUID batchId, String type, String status, boolean includeClosed, int page, int size) {
        if (type != null && !TYPES.contains(type)) throw validation("Choose a valid alert type.");
        if (status != null && !STATUSES.contains(status)) throw validation("Choose a valid alert status.");
        var pageable = pageRequest(page, size, Sort.by(Sort.Direction.DESC, "openedAt", "id"));
        UUID storeId = storeService.getStoreId();
        Page<Alert> results;
        if (batchId != null) {
            if (type != null && status != null) results = alertRepository.findByStoreIdAndBatchIdAndTypeAndStatus(storeId, batchId, type, status, pageable);
            else if (type != null) results = alertRepository.findByStoreIdAndBatchIdAndType(storeId, batchId, type, pageable);
            else if (status != null) results = alertRepository.findByStoreIdAndBatchIdAndStatus(storeId, batchId, status, pageable);
            else results = alertRepository.findByStoreIdAndBatchId(storeId, batchId, pageable);
        } else if (includeClosed) {
            if (type != null && status != null) results = alertRepository.findByStoreIdAndTypeAndStatus(storeId, type, status, pageable);
            else if (type != null) results = alertRepository.findByStoreIdAndType(storeId, type, pageable);
            else if (status != null) results = alertRepository.findByStoreIdAndStatus(storeId, status, pageable);
            else results = alertRepository.findByStoreId(storeId, pageable);
        } else {
            if (type != null && status != null) results = alertRepository.findByStoreIdAndConditionActiveTrueAndTypeAndStatus(storeId, type, status, pageable);
            else if (type != null) results = alertRepository.findByStoreIdAndConditionActiveTrueAndType(storeId, type, pageable);
            else if (status != null) results = alertRepository.findByStoreIdAndConditionActiveTrueAndStatus(storeId, status, pageable);
            else results = alertRepository.findByStoreIdAndConditionActiveTrue(storeId, pageable);
        }
        return new AlertPageResponse(results.map(AlertResponse::from).getContent(), page, size,
                results.getTotalElements(), results.getTotalPages());
    }

    @Transactional(timeout = 10)
    public AlertResponse review(UUID alertId, ReviewAlertRequest reviewAlertRequest) {
        UUID storeId = storeService.getStoreId();
        var actor = developmentActorRepository.findByStoreIdAndUsername(storeId, "local-development-" + storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ACTOR_UNAVAILABLE",
                        "Initialize the development actor first."));
        Alert alert = alertRepository.findByStoreIdAndId(storeId, alertId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Alert not found."));
        String requestedStatus = reviewAlertRequest.status();
        String note = reviewAlertRequest.note() == null ? null : reviewAlertRequest.note().strip();
        if ("RESOLVED".equals(requestedStatus) && (note == null || note.isBlank())) {
            throw validation("A resolution note is required.");
        }
        if ("RESOLVED".equals(alert.getStatus()) && "RESOLVED".equals(requestedStatus)
                && note.equals(alert.getResolutionNote())) return AlertResponse.from(alert);
        if (alert.getVersion() != reviewAlertRequest.version()) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Alert changed. Reload it before reviewing.");
        }
        if (!alert.isConditionActive() || "RESOLVED".equals(alert.getStatus())
                || ("ACKNOWLEDGED".equals(alert.getStatus()) && !"RESOLVED".equals(requestedStatus))
                || ("OPEN".equals(alert.getStatus()) && !Set.of("ACKNOWLEDGED", "RESOLVED").contains(requestedStatus))) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION", "This alert cannot move to that review state.");
        }
        String previousStatus = alert.getStatus();
        alert.setStatus(requestedStatus);
        alert.setVersion(alert.getVersion() + 1);
        if ("RESOLVED".equals(requestedStatus)) {
            alert.setResolutionNote(note);
            alert.setResolvedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        }
        alertRepository.saveAndFlush(alert);
        alertConditionService.record(storeId, alert, previousStatus, requestedStatus, note, actor.getId(),
                clock.instant().truncatedTo(ChronoUnit.MICROS),
                "RESOLVED".equals(requestedStatus) ? "MANUAL_RESOLUTION" : "MANUAL_ACKNOWLEDGMENT");
        return AlertResponse.from(alert);
    }

    @Transactional(readOnly = true)
    public AlertReviewHistoryResponse history(UUID alertId, int page, int size) {
        UUID storeId = storeService.getStoreId();
        alertRepository.findFirstByStoreIdAndId(storeId, alertId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Alert not found."));
        var pageable = pageRequest(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var events = alertReviewEventRepository.findByStoreIdAndAlertId(storeId, alertId, pageable);
        return new AlertReviewHistoryResponse(events.map(AlertReviewHistoryResponse.Item::from).getContent(),
                page, size, events.getTotalElements(), events.getTotalPages());
    }

    private PageRequest pageRequest(int page, int size, Sort sort) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw validation("Choose a nonnegative page within range and a size from 1 to 100.");
        }
        return PageRequest.of(page, size, sort);
    }

    private ApiException validation(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
