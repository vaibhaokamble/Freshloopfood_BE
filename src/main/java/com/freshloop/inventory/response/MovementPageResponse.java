package com.freshloop.inventory.response;

import java.time.Instant;
import java.util.List;
import com.freshloop.inventory.entity.StockMovement;
import org.springframework.data.domain.Page;

public record MovementPageResponse(List<MovementResponse> items, int page, int size, long totalElements, int totalPages) {
    public record MovementResponse(String id, long delta, String type, String receiptId, String saleId,
            String wasteEventId, String actorId, String actorLabel, Instant createdAt) {
        static MovementResponse from(StockMovement movement) {
            return new MovementResponse(movement.getId().toString(), movement.getDelta(), movement.getType(),
                    movement.getReceiptId() == null ? null : movement.getReceiptId().toString(),
                    movement.getSaleId() == null ? null : movement.getSaleId().toString(),
                    movement.getWasteEventId() == null ? null : movement.getWasteEventId().toString(),
                    movement.getActorId().toString(), "Local development", movement.getCreatedAt());
        }
    }
    public static MovementPageResponse from(Page<StockMovement> movements) {
        return new MovementPageResponse(movements.getContent().stream().map(MovementResponse::from).toList(),
                movements.getNumber(), movements.getSize(), movements.getTotalElements(), movements.getTotalPages());
    }
}
