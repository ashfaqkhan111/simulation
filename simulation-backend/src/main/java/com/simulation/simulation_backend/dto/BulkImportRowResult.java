package com.simulation.simulation_backend.dto;

public record BulkImportRowResult(
    int rowNumber,
    String username,
    String email,
    String fullName,
    String status,
    String generatedPassword,
    String message
) {}
