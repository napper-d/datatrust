package com.example.datatrust.web.dto;

import java.time.Instant;

/** 套件列表项。 */
public record SuiteSummary(
        Long id,
        String name,
        String version,
        String dataset,
        int cases,
        int implementations,
        Instant createdAt
) {
}
