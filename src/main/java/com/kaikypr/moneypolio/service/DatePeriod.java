package com.kaikypr.moneypolio.service;

import java.time.LocalDate;

/**
 * Period of a summary. Both dates are required and inclusive, and were already validated by the DTO.
 * It has no owner: the user id is always a separate parameter.
 */
public record DatePeriod(LocalDate startDate, LocalDate endDate) {
}
