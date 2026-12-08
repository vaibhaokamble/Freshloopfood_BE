package com.freshloop.inventory.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import com.freshloop.inventory.entity.StockMovement;
import org.springframework.data.domain.Page;

public record MovementPageResponse(List<MovementResponse> items, int page, int size, long totalElements, int totalPages) {
    public record MovementResponse(String id, long delta, String type, String receiptId, String saleId,
            String wasteEventId, String stockCountId, String supplierReturnId, String actorId, String actorLabel, Instant createdAt) {
        static MovementResponse from(StockMovement movement, String actorLabel) {
            return new MovementResponse(movement.getId().toString(), movement.getDelta(), movement.getType(),
                    movement.getReceiptId() == null ? null : movement.getReceiptId().toString(),
                    movement.getSaleId() == null ? null : movement.getSaleId().toString(),
                    movement.getWasteEventId() == null ? null : movement.getWasteEventId().toString(),
                    movement.getStockCountId() == null ? null : movement.getStockCountId().toString(),
                    movement.getSupplierReturnId() == null ? null : movement.getSupplierReturnId().toString(),
                    movement.getActorId().toString(), actorLabel, movement.getCreatedAt());
        }
    }
    public static MovementPageResponse from(Page<StockMovement> movements, Function<UUID, String> actorLabel) {
        return new MovementPageResponse(movements.getContent().stream().map(movement ->
                MovementResponse.from(movement, actorLabel.apply(movement.getActorId()))).toList(),
                movements.getNumber(), movements.getSize(), movements.getTotalElements(), movements.getTotalPages());
    }
}
