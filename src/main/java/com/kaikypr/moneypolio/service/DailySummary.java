package com.kaikypr.moneypolio.service;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One day of the daily summary. Income and expense are of that day only, always positive or zero.
 * The balance is accumulated: the whole history up to the end of that day. It can be negative.
 */
public record DailySummary(LocalDate date, BigDecimal income, BigDecimal expense, BigDecimal balance) {
}
