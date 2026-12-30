package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.service.DailySummary;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailySummaryResponse(LocalDate date, BigDecimal income, BigDecimal expense, BigDecimal balance) {

    // Always answer with 2 decimals, whatever scale the values come with
    public static DailySummaryResponse from(DailySummary dailySummary) {
        return new DailySummaryResponse(dailySummary.date(), dailySummary.income().setScale(2),
                dailySummary.expense().setScale(2), dailySummary.balance().setScale(2));
    }
}
