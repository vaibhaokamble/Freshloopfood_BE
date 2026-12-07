package com.freshloop.settings.service;

import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.shared.error.ApiException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.ZoneId;

@Service
@RequiredArgsConstructor
public class StoreService {
    private final StoreRepository storeRepository;
    private final CurrentActorService currentActorService;

    public UUID getStoreId() {
        return currentActorService.authenticatedUser().map(user -> user.storeId()).orElseGet(() ->
                storeRepository.findFirstByOrderByCreatedAtAscIdAsc().orElseThrow(() ->
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORE_UNAVAILABLE", "Initialize the store first.")).getId());
    }

    public ZoneId getStoreZoneId() {
        return ZoneId.of(storeRepository.findStoreReferenceById(getStoreId()).orElseThrow(() ->
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORE_UNAVAILABLE", "Initialize the store first.")).getTimezone());
    }

    @Transactional
    public void increaseInventoryRevision(UUID storeId) {
        var store = storeRepository.findById(storeId).orElseThrow();
        store.setInventoryRevision(Math.addExact(store.getInventoryRevision(), 1));
        storeRepository.saveAndFlush(store);
    }
}
