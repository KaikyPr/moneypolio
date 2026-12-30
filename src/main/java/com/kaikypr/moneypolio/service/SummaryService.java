package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.repository.CategoryTotal;
import com.kaikypr.moneypolio.repository.DailyTotal;
import com.kaikypr.moneypolio.repository.MonthlyTotal;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class SummaryService {

    private final TransactionRepository transactionRepository;

    public SummaryService(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryTotal> totalsByCategory(Long userId, DatePeriod period) {
        return transactionRepository.sumByCategoryByUserId(userId, period.startDate(), period.endDate());
    }

    /** One item per month of the period, in ascending order. Months without transactions come with zeros. */
    @Transactional(readOnly = true)
    public List<MonthlyTotal> totalsByMonth(Long userId, MonthPeriod period) {
        Map<YearMonth, MonthlyTotal> totalsByMonth = transactionRepository.sumByMonthByUserId(userId,
                        period.startMonth().atDay(1), period.endMonth().atEndOfMonth()).stream()
                .collect(Collectors.toMap(MonthlyTotal::month, Function.identity()));

        List<MonthlyTotal> result = new ArrayList<>();
        for (YearMonth month = period.startMonth(); !month.isAfter(period.endMonth()); month = month.plusMonths(1)) {
            result.add(totalsByMonth.getOrDefault(month,
                    new MonthlyTotal(month, BigDecimal.ZERO, BigDecimal.ZERO)));
        }
        return result;
    }

    /**
     * One item per day of the period, in ascending order. Days without transactions come with zeros and
     * repeat the previous balance. The balance starts from the whole history before the period.
     */
    @Transactional(readOnly = true)
    public List<DailySummary> totalsByDay(Long userId, DatePeriod period) {
        BigDecimal balance = transactionRepository.calculateBalanceBeforeDateByUserId(userId, period.startDate());
        Map<LocalDate, DailyTotal> totalsByDay = transactionRepository.sumByDayByUserId(userId,
                        period.startDate(), period.endDate()).stream()
                .collect(Collectors.toMap(DailyTotal::date, Function.identity()));

        List<DailySummary> result = new ArrayList<>();
        for (LocalDate date = period.startDate(); !date.isAfter(period.endDate()); date = date.plusDays(1)) {
            DailyTotal total = totalsByDay.getOrDefault(date,
                    new DailyTotal(date, BigDecimal.ZERO, BigDecimal.ZERO));
            balance = balance.add(total.income()).subtract(total.expense());
            result.add(new DailySummary(date, total.income(), total.expense(), balance));
        }
        return result;
    }
}
