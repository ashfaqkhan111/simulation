package com.simulation.simulation_backend.dto;

import com.simulation.simulation_backend.entity.UserRole;
import java.time.LocalDateTime;

public record RegisteredStudentResponse(
    Long id,
    String username,
    String email,
    String fullName,
    UserRole role,
    String generatedPassword,
    LocalDateTime createdAt
) {}
