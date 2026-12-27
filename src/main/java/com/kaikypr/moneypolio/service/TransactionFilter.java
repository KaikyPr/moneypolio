package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.TransactionType;

import java.time.LocalDate;

/**
 * Optional filters for listing transactions, combined with AND. A null field means "no filter":
 * a null sort falls back to DATE and a null limit means no limit. Both dates are inclusive.
 * It has no owner: the user id is always a separate parameter.
 */
public record TransactionFilter(LocalDate startDate, LocalDate endDate, Long categoryId,
                                TransactionType type, TransactionSort sort, Integer limit) {

    public static TransactionFilter unfiltered() {
        return new TransactionFilter(null, null, null, null, null, null);
    }
}
