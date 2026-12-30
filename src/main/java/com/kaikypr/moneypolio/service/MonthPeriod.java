package com.kaikypr.moneypolio.service;

import java.time.YearMonth;

/**
 * Period of a monthly summary. Both months are required and inclusive, and were already validated by the DTO.
 * It has no owner: the user id is always a separate parameter.
 */
public record MonthPeriod(YearMonth startMonth, YearMonth endMonth) {
}
