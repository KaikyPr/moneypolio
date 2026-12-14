package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.entity.TransactionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoryCreateRequest(
        @NotBlank @Size(max = 50) String name,
        @NotNull TransactionType type) {
}