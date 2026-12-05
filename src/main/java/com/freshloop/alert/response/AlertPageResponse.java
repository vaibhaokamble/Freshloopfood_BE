package com.freshloop.alert.response;

import java.util.List;

public record AlertPageResponse(List<AlertResponse> items, int page, int size, long totalElements, int totalPages) {
}
