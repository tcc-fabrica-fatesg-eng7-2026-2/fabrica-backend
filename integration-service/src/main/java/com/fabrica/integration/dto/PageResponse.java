package com.fabrica.integration.dto;

import org.springframework.data.domain.Page;

import java.util.List;

public record PageResponse<T>(
    List<T> data,
    com.fabrica.platform.dto.PageResponse.PageMeta meta
) {
    public static <T> PageResponse<T> from(Page<T> page) {
        com.fabrica.platform.dto.PageResponse<T> canonical = com.fabrica.platform.dto.PageResponse.from(page);
        return new PageResponse<>(canonical.data(), canonical.meta());
    }
}
