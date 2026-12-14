package com.kaikypr.moneypolio.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CategoryRenameRequest(@NotBlank @Size(max = 50) String name) {
}
