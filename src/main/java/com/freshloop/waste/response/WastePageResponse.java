package com.freshloop.waste.response;

import com.freshloop.waste.entity.WasteEvent;
import java.util.List;
import org.springframework.data.domain.Page;

public record WastePageResponse(List<WasteResponse> items, int page, int size, long totalElements, int totalPages) {
    public static WastePageResponse from(Page<WasteEvent> wasteEvents) {
        return new WastePageResponse(wasteEvents.map(WasteResponse::from).getContent(), wasteEvents.getNumber(),
                wasteEvents.getSize(), wasteEvents.getTotalElements(), wasteEvents.getTotalPages());
    }
}
