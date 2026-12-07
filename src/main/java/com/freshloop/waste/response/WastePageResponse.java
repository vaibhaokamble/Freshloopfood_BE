package com.freshloop.waste.response;

import com.freshloop.waste.entity.WasteEvent;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.data.domain.Page;

public record WastePageResponse(List<WasteResponse> items, int page, int size, long totalElements, int totalPages) {
    public static WastePageResponse from(Page<WasteEvent> wasteEvents, Function<UUID, String> actorLabel) {
        return new WastePageResponse(wasteEvents.map(event -> WasteResponse.from(event, actorLabel.apply(event.getCreatedBy()))).getContent(), wasteEvents.getNumber(),
                wasteEvents.getSize(), wasteEvents.getTotalElements(), wasteEvents.getTotalPages());
    }
}
