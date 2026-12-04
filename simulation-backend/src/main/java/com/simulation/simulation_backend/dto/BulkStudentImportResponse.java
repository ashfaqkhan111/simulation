package com.simulation.simulation_backend.dto;

import java.util.List;

public record BulkStudentImportResponse(
    int totalRows,
    int createdCount,
    int failedCount,
    List<BulkImportRowResult> results
) {}
