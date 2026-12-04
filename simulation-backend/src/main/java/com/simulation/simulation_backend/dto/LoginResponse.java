package com.simulation.simulation_backend.dto;

import com.simulation.simulation_backend.entity.UserRole;

public record LoginResponse(
  String accessToken,
  String refreshToken,
  String tokenType,
  Long expiresIn,
  UserRole role,
  String username,
  String fullName
) {}
