package com.parkflow.api.dto;

import com.parkflow.validation.LicensePlateRules;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VehicleEntryRequest(
    @NotBlank
    @Pattern (regexp = LicensePlateRules.PLATE_REGEX) 
    String plateNumber
) {}
