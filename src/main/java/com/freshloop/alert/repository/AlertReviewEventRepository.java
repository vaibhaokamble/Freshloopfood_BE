package com.freshloop.alert.repository;

import com.freshloop.alert.entity.AlertReviewEvent;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface AlertReviewEventRepository extends Repository<AlertReviewEvent, UUID> {
    AlertReviewEvent save(AlertReviewEvent event);
    Page<AlertReviewEvent> findByStoreIdAndAlertId(UUID storeId, UUID alertId, Pageable pageable);
}
