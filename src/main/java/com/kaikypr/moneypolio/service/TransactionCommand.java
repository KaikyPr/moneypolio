package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Input data for creating or updating a transaction, grouped so the service methods
 * do not need five loose parameters. It has no owner: the user id is always a separate parameter.
 */
public record TransactionCommand(String description, BigDecimal amount, TransactionType type,
                                 LocalDate date, Long categoryId) {
}
