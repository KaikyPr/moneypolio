package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.repository.MonthlyTotal;

import java.math.BigDecimal;
import java.time.YearMonth;

public record MonthlyTotalResponse(YearMonth month, BigDecimal income, BigDecimal expense, BigDecimal net) {

    // Always answer with 2 decimals, whatever scale the values come with
    public static MonthlyTotalResponse from(MonthlyTotal monthlyTotal) {
        return new MonthlyTotalResponse(monthlyTotal.month(), monthlyTotal.income().setScale(2),
                monthlyTotal.expense().setScale(2), monthlyTotal.net().setScale(2));
    }
}
