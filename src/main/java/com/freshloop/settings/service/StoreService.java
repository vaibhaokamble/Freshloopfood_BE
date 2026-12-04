package com.freshloop.settings.service;

import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.shared.error.ApiException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StoreService {
    private final StoreRepository storeRepository;

    public UUID getStoreId() {
        return storeRepository.findFirstByOrderByCreatedAtAscIdAsc().orElseThrow(() ->
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORE_UNAVAILABLE", "Initialize the store first.")).getId();
    }
}
