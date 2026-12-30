package com.kaikypr.moneypolio.repository;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Income and expense of one month. Both are always positive or zero; only net() can be negative.
 */
public record MonthlyTotal(YearMonth month, BigDecimal income, BigDecimal expense) {

    /**
     * Called by the JPQL constructor expression of TransactionRepository.sumByMonthByUserId.
     * The query passes the values by position, so the parameter order must match its SELECT.
     */
    public MonthlyTotal(Integer year, Integer month, BigDecimal income, BigDecimal expense) {
        this(YearMonth.of(year, month), income, expense);
    }

    /** Result of this month only, not accumulated. */
    public BigDecimal net() {
        return income.subtract(expense);
    }
}
