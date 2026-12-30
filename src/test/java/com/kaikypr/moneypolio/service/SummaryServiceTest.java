package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.repository.CategoryTotal;
import com.kaikypr.moneypolio.repository.MonthlyTotal;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test for SummaryService: no Spring context, no database.
 * The repository is a Mockito mock (strict stubs).
 */
@ExtendWith(MockitoExtension.class)
class SummaryServiceTest {

    private static final Long USER_ID = 1L;
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);

    @Mock
    private TransactionRepository transactionRepository;

    private SummaryService summaryService;

    @BeforeEach
    void setUp() {
        summaryService = new SummaryService(transactionRepository);
    }

    @Test
    void totalsByCategoryPassesTheUserAndTheDatesInOrderAndReturnsTheListUnchanged() {
        List<CategoryTotal> totals = List.of(
                new CategoryTotal(20L, "Food", TransactionType.EXPENSE, new BigDecimal("65.50")),
                new CategoryTotal(21L, "Salary", TransactionType.INCOME, new BigDecimal("1000.00")));
        when(transactionRepository.sumByCategoryByUserId(USER_ID, DEC_1, DEC_31)).thenReturn(totals);

        List<CategoryTotal> result = summaryService.totalsByCategory(USER_ID, new DatePeriod(DEC_1, DEC_31));

        assertThat(result).isSameAs(totals);
        verify(transactionRepository).sumByCategoryByUserId(USER_ID, DEC_1, DEC_31);
        verifyNoMoreInteractions(transactionRepository);
    }

    // ---------- totalsByMonth ----------

    @Test
    void totalsByMonthQueriesFromTheFirstDayToTheLastDayOfThePeriod() {
        summaryService.totalsByMonth(USER_ID, period("2026-11", "2026-12"));

        verify(transactionRepository).sumByMonthByUserId(USER_ID, LocalDate.of(2026, 11, 1), DEC_31);
        verifyNoMoreInteractions(transactionRepository);
    }

    @Test
    void totalsByMonthEndsOnDay29InALeapFebruary() {
        summaryService.totalsByMonth(USER_ID, period("2028-01", "2028-02"));

        verify(transactionRepository).sumByMonthByUserId(USER_ID,
                LocalDate.of(2028, 1, 1), LocalDate.of(2028, 2, 29));
        verifyNoMoreInteractions(transactionRepository);
    }

    @Test
    void totalsByMonthFillsEmptyMonthsAtTheStartMiddleAndEndAcrossTheYearChange() {
        when(transactionRepository.sumByMonthByUserId(USER_ID, LocalDate.of(2026, 10, 1), LocalDate.of(2027, 2, 28)))
                .thenReturn(List.of(
                        month("2026-11", "100.00", "30.00"),
                        month("2027-01", "0.00", "45.50")));

        assertThatMonths(summaryService.totalsByMonth(USER_ID, period("2026-10", "2027-02"))).containsExactly(
                month("2026-10", "0", "0"),
                month("2026-11", "100.00", "30.00"),
                month("2026-12", "0", "0"),
                month("2027-01", "0", "45.50"),
                month("2027-02", "0", "0"));
    }

    @Test
    void totalsByMonthReturnsOneItemForASingleMonth() {
        when(transactionRepository.sumByMonthByUserId(USER_ID, DEC_1, DEC_31))
                .thenReturn(List.of(month("2026-12", "1000.00", "69.90")));

        assertThatMonths(summaryService.totalsByMonth(USER_ID, period("2026-12", "2026-12")))
                .containsExactly(month("2026-12", "1000.00", "69.90"));
    }

    @Test
    void totalsByMonthReturnsEveryMonthWithZerosWhenThereAreNoTransactions() {
        when(transactionRepository.sumByMonthByUserId(USER_ID, LocalDate.of(2026, 11, 1), DEC_31))
                .thenReturn(List.of());

        assertThatMonths(summaryService.totalsByMonth(USER_ID, period("2026-11", "2026-12"))).containsExactly(
                month("2026-11", "0", "0"),
                month("2026-12", "0", "0"));
    }

    @Test
    void netIsIncomeMinusExpenseAndCanBePositiveNegativeOrZero() {
        assertThat(month("2026-12", "1000.00", "69.90").net()).isEqualByComparingTo("930.10");
        assertThat(month("2026-12", "10.00", "69.90").net()).isEqualByComparingTo("-59.90");
        assertThat(month("2026-12", "50.00", "50.00").net()).isEqualByComparingTo("0");
    }

    // ---------- helpers ----------

    /** Compares every field, with BigDecimal by value: 0 and 0.00 are the same here. */
    private static ListAssert<MonthlyTotal> assertThatMonths(List<MonthlyTotal> months) {
        return assertThat(months)
                .usingRecursiveFieldByFieldElementComparator(RecursiveComparisonConfiguration.builder()
                        .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                        .build());
    }

    private static MonthPeriod period(String startMonth, String endMonth) {
        return new MonthPeriod(YearMonth.parse(startMonth), YearMonth.parse(endMonth));
    }

    private static MonthlyTotal month(String month, String income, String expense) {
        return new MonthlyTotal(YearMonth.parse(month), new BigDecimal(income), new BigDecimal(expense));
    }
}
