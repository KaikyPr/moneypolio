package com.kaikypr.moneypolio.repository;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Income and expense of one day. Both are always positive or zero.
 * It has no balance: the balance depends on the previous days, and SummaryService accumulates it.
 *
 * Created by the JPQL constructor expression of TransactionRepository.sumByDayByUserId.
 * The query passes the values by position, so the field order must match its SELECT.
 */
public record DailyTotal(LocalDate date, BigDecimal income, BigDecimal expense) {
}
