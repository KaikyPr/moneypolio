package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.repository.CategoryTotal;
import com.kaikypr.moneypolio.repository.DailyTotal;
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

    // ---------- totalsByDay ----------

    @Test
    void totalsByDayPassesTheUserAndTheDatesAndMakesOnlyOneCallToEachQuery() {
        when(transactionRepository.calculateBalanceBeforeDateByUserId(USER_ID, DEC_1)).thenReturn(BigDecimal.ZERO);

        summaryService.totalsByDay(USER_ID, new DatePeriod(DEC_1, DEC_31));

        // verify means exactly once: 31 days must not become 31 queries
        verify(transactionRepository).calculateBalanceBeforeDateByUserId(USER_ID, DEC_1);
        verify(transactionRepository).sumByDayByUserId(USER_ID, DEC_1, DEC_31);
        verifyNoMoreInteractions(transactionRepository);
    }

    @Test
    void totalsByDayStartsFromTheHistoryPlusTheTransactionsOfTheFirstDay() {
        assertThatByValue(totalsByDay("2026-12-01", "2026-12-02", "500.00",
                row("2026-12-01", "100.00", "25.50"))).containsExactly(
                day("2026-12-01", "100.00", "25.50", "574.50"),
                day("2026-12-02", "0", "0", "574.50"));
    }

    @Test
    void totalsByDayFillsEmptyDaysAtTheStartMiddleAndEndRepeatingTheBalance() {
        assertThatByValue(totalsByDay("2026-12-01", "2026-12-05", "500.00",
                row("2026-12-02", "0", "25.50"),
                row("2026-12-04", "1000.00", "0"))).containsExactly(
                day("2026-12-01", "0", "0", "500.00"),
                day("2026-12-02", "0", "25.50", "474.50"),
                day("2026-12-03", "0", "0", "474.50"),
                day("2026-12-04", "1000.00", "0", "1474.50"),
                day("2026-12-05", "0", "0", "1474.50"));
    }

    @Test
    void totalsByDayAccumulatesTwoDaysWithTheSameValues() {
        assertThatByValue(totalsByDay("2026-12-01", "2026-12-02", "0",
                row("2026-12-01", "100.00", "30.00"),
                row("2026-12-02", "100.00", "30.00"))).containsExactly(
                day("2026-12-01", "100.00", "30.00", "70.00"),
                day("2026-12-02", "100.00", "30.00", "140.00"));
    }

    @Test
    void totalsByDayBalanceCrossesFromPositiveToNegativeAndBack() {
        assertThatByValue(totalsByDay("2026-12-01", "2026-12-03", "0",
                row("2026-12-01", "50.00", "0"),
                row("2026-12-02", "0", "80.00"),
                row("2026-12-03", "100.00", "0"))).containsExactly(
                day("2026-12-01", "50.00", "0", "50.00"),
                day("2026-12-02", "0", "80.00", "-30.00"),
                day("2026-12-03", "100.00", "0", "70.00"));
    }

    @Test
    void totalsByDayAcceptsANegativeInitialBalance() {
        assertThatByValue(totalsByDay("2026-12-01", "2026-12-02", "-200.00",
                row("2026-12-02", "50.00", "10.00"))).containsExactly(
                day("2026-12-01", "0", "0", "-200.00"),
                day("2026-12-02", "50.00", "10.00", "-160.00"));
    }

    @Test
    void totalsByDayCrossesTheYearChangeInOrder() {
        assertThatByValue(totalsByDay("2026-12-31", "2027-01-02", "10.00",
                row("2026-12-31", "0", "1.00"),
                row("2027-01-01", "0", "2.00"))).containsExactly(
                day("2026-12-31", "0", "1.00", "9.00"),
                day("2027-01-01", "0", "2.00", "7.00"),
                day("2027-01-02", "0", "0", "7.00"));
    }

    @Test
    void totalsByDayIncludesDay29OfALeapFebruary() {
        assertThatByValue(totalsByDay("2028-02-28", "2028-03-01", "10.00",
                row("2028-02-29", "5.00", "0"))).containsExactly(
                day("2028-02-28", "0", "0", "10.00"),
                day("2028-02-29", "5.00", "0", "15.00"),
                day("2028-03-01", "0", "0", "15.00"));
    }

    @Test
    void totalsByDayReturnsOneItemForASingleDay() {
        assertThatByValue(totalsByDay("2026-12-01", "2026-12-01", "500.00",
                row("2026-12-01", "0", "25.50"))).containsExactly(
                day("2026-12-01", "0", "25.50", "474.50"));
    }

    @Test
    void totalsByDayReturns366ItemsInOrderForAPeriodOf366Days() {
        List<DailySummary> result = totalsByDay("2026-01-01", "2027-01-01", "0");

        assertThat(result).hasSize(366);
        assertThat(result).extracting(DailySummary::date)
                .containsExactlyElementsOf(LocalDate.of(2026, 1, 1).datesUntil(LocalDate.of(2027, 1, 2)).toList());
    }

    @Test
    void totalsByDayRepeatsTheInitialBalanceWhenThereAreNoTransactionsInThePeriod() {
        assertThatByValue(totalsByDay("2026-12-01", "2026-12-03", "500.00")).containsExactly(
                day("2026-12-01", "0", "0", "500.00"),
                day("2026-12-02", "0", "0", "500.00"),
                day("2026-12-03", "0", "0", "500.00"));
    }

    // ---------- helpers ----------

    private static ListAssert<MonthlyTotal> assertThatMonths(List<MonthlyTotal> months) {
        return assertThatByValue(months);
    }

    /** Calls the service with a mocked initial balance and the mocked rows of the daily query. */
    private List<DailySummary> totalsByDay(String startDate, String endDate, String initialBalance,
                                           DailyTotal... rows) {
        DatePeriod period = new DatePeriod(LocalDate.parse(startDate), LocalDate.parse(endDate));
        when(transactionRepository.calculateBalanceBeforeDateByUserId(USER_ID, period.startDate()))
                .thenReturn(new BigDecimal(initialBalance));
        when(transactionRepository.sumByDayByUserId(USER_ID, period.startDate(), period.endDate()))
                .thenReturn(List.of(rows));
        return summaryService.totalsByDay(USER_ID, period);
    }

    private static DailyTotal row(String date, String income, String expense) {
        return new DailyTotal(LocalDate.parse(date), new BigDecimal(income), new BigDecimal(expense));
    }

    private static DailySummary day(String date, String income, String expense, String balance) {
        return new DailySummary(LocalDate.parse(date), new BigDecimal(income), new BigDecimal(expense),
                new BigDecimal(balance));
    }

    /** Compares every field, with BigDecimal by value: 0 and 0.00 are the same here. */
    private static <T> ListAssert<T> assertThatByValue(List<T> totals) {
        return assertThat(totals)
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
