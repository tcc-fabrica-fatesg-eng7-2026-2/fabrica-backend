package com.fabrica.iam.dto;

import java.util.List;

public record InstrumentadorPageResponse(
    List<InstrumentadorResponse> data,
    PageMeta meta
) {
    public record PageMeta(
        int page,
        int size,
        long totalElements,
        int totalPages
    ) {
    }
}
