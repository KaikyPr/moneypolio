package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.service.TransactionCommand;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

// Used by both POST and PUT: PUT replaces every field, so the rules are the same
public record TransactionRequest(
        @NotBlank @Size(max = 255) String description,
        @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount,
        @NotNull TransactionType type,
        @NotNull LocalDate date,
        @NotNull Long categoryId) {

    public TransactionCommand toCommand() {
        return new TransactionCommand(description, amount, type, date, categoryId);
    }
}
