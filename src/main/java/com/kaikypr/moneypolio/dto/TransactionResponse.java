package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TransactionResponse(Long id, String description, BigDecimal amount,
                                  TransactionType type, LocalDate date, Long categoryId) {

    public static TransactionResponse from(Transaction transaction) {
        // Called outside the JPA session (open-in-view=false): only getId() is safe on the LAZY
        // category proxy, because the proxy already holds the id. Any other field would fail.
        return new TransactionResponse(
                transaction.getId(),
                transaction.getDescription(),
                transaction.getAmount().setScale(2),
                transaction.getType(),
                transaction.getDate(),
                transaction.getCategory().getId());
    }
}
