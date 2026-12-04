package com.freshloop.inventory.response;

import java.util.List;
import java.time.LocalDate;
import com.freshloop.inventory.entity.InventoryBatch;
import org.springframework.data.domain.Page;

public record BatchPageResponse(List<BatchResponse> items, int page, int size, long totalElements, int totalPages) {
    public static BatchPageResponse from(Page<InventoryBatch> batches, LocalDate today) {
        return new BatchPageResponse(batches.getContent().stream().map(batch -> BatchResponse.from(batch, today)).toList(),
                batches.getNumber(), batches.getSize(), batches.getTotalElements(), batches.getTotalPages());
    }
}
