package com.freshloop.purchasing.service;

import com.freshloop.inventory.repository.ReceiptRepository;
import com.freshloop.purchasing.response.PurchaseOrderHistoryResponse;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PurchaseOrderHistoryService {
    private final PurchaseOrderService orders;
    private final ReceiptRepository receipts;
    private final StoreService stores;

    // Totals and delivery pages must see the same snapshot if a receipt or cancellation commits during this read.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PurchaseOrderHistoryResponse get(UUID id, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Use a nonnegative page and size from 1 to 100.");
        var order = orders.get(id);
        var deliveries = receipts.findOrderDeliveries(stores.getStoreId(), id, PageRequest.of(page, size));
        return new PurchaseOrderHistoryResponse(order, deliveries.map(PurchaseOrderHistoryResponse.Delivery::from).getContent(),
                page, size, deliveries.getTotalElements(), deliveries.getTotalPages());
    }
}
