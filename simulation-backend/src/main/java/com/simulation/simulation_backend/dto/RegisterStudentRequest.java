package com.simulation.simulation_backend.dto;

public record RegisterStudentRequest(
    String username,
    String email,
    String fullName,
    String password
) {}
