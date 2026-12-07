package com.freshloop.waste.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.freshloop.waste.entity.WasteEvent;
import java.time.Instant;

public record WasteResponse(String id, String batchId, String productId, String productName,
        @JsonProperty("sku") String stockKeepingUnit, String unit, String batchCode, long quantity,
        String reason, String note, String unitCost, String totalCost, Instant createdAt, String createdBy,
        String actorLabel) {
    public static WasteResponse from(WasteEvent wasteEvent, String actorLabel) {
        return new WasteResponse(wasteEvent.getId().toString(), wasteEvent.getBatchId().toString(),
                wasteEvent.getProductId().toString(), wasteEvent.getProductName(), wasteEvent.getStockKeepingUnit(),
                wasteEvent.getUnit(), wasteEvent.getBatchCode(), wasteEvent.getQuantity(), wasteEvent.getReason(),
                wasteEvent.getNote(), wasteEvent.getUnitCost().toPlainString(), wasteEvent.getTotalCost().toPlainString(),
                wasteEvent.getCreatedAt(), wasteEvent.getCreatedBy().toString(), actorLabel);
    }
}
