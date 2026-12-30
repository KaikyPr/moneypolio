package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Repository test for the summary queries of TransactionRepository against the real PostgreSQL database.
 *
 * "Transaction" is com.kaikypr.moneypolio.entity.Transaction (explicit import above).
 * Category totals are compared with new BigDecimal("...") by equals, so the test also checks the scale:
 * a SUM of NUMERIC(12,2) comes back with 2 decimals.
 * Monthly totals, daily totals and balances are compared by value (compareTo): a zero may come as 0 instead of 0.00, and the DTO
 * is what guarantees the 2 decimals.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
class TransactionSummaryRepositoryTest {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY_5 = LocalDate.of(2026, 12, 5);
    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);
    private static final LocalDate JAN_1 = LocalDate.of(2027, 1, 1);

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private TransactionRepository transactionRepository;

    // ---------- sumByCategoryByUserId ----------

    @Test
    void sumsTheTransactionsOfTheSameCategoryWithExactCents() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // 0.10 + 0.20 + 0.70 would not be exact with double
        persistTransaction("0.10", DAY_1, foodA);
        persistTransaction("0.20", DAY_5, foodA);
        persistTransaction("0.70", DAY_5, foodA);
        flushAndClear();

        assertThat(sumDecember(userA)).containsExactly(total(foodA, "1.00"));
    }

    @Test
    void sumsTransactionsWithTheSameAmountEveryTime() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // SUM(DISTINCT t.amount) would count the repeated amount only once and return 10.00
        persistTransaction("10.00", DAY_1, foodA);
        persistTransaction("10.00", DAY_5, foodA);
        flushAndClear();

        assertThat(sumDecember(userA)).containsExactly(total(foodA, "20.00"));
    }

    @Test
    void includesTheFirstAndLastDayAndExcludesTheDaysAround() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // Each amount uses its own digit, so a wrong total shows which day was wrongly added or left out
        persistTransaction("1000.00", NOV_30, foodA);
        persistTransaction("1.00", DAY_1, foodA);
        persistTransaction("20.00", DEC_31, foodA);
        persistTransaction("300.00", JAN_1, foodA);
        flushAndClear();

        assertThat(sumDecember(userA)).containsExactly(total(foodA, "21.00"));
    }

    @Test
    void ordersByTypeThenTotalDescendingThenCategoryId() {
        User userA = persistUser("User A");
        // Ids grow in this order, which is not the expected order of the result
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category smallA = persistCategory("Small", TransactionType.EXPENSE, userA);
        Category tiedFirstA = persistCategory("Tied Z", TransactionType.EXPENSE, userA);
        Category tiedSecondA = persistCategory("Tied A", TransactionType.EXPENSE, userA);
        Category bigA = persistCategory("Big", TransactionType.EXPENSE, userA);
        // The income has the biggest total, so ordering by total alone would put it first
        persistTransaction("5000.00", DAY_1, salaryA);
        // 9.00 against 50.00 and 100.00: ordering the totals as text would fail
        persistTransaction("9.00", DAY_1, smallA);
        persistTransaction("50.00", DAY_1, tiedSecondA);
        persistTransaction("50.00", DAY_1, tiedFirstA);
        persistTransaction("100.00", DAY_1, bigA);
        flushAndClear();

        assertThat(sumDecember(userA)).containsExactly(
                total(bigA, "100.00"),
                total(tiedFirstA, "50.00"),
                total(tiedSecondA, "50.00"),
                total(smallA, "9.00"),
                total(salaryA, "5000.00"));
    }

    @Test
    void leavesOutCategoriesWithoutTransactionsInThePeriod() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category travelA = persistCategory("Travel", TransactionType.EXPENSE, userA);
        persistCategory("Never used", TransactionType.EXPENSE, userA);
        persistTransaction("10.00", DAY_5, foodA);
        persistTransaction("900.00", NOV_30, travelA);
        flushAndClear();

        assertThat(sumDecember(userA)).containsExactly(total(foodA, "10.00"));
    }

    @Test
    void keepsCategoriesWithTheSameNameAndDifferentTypesApart() {
        User userA = persistUser("User A");
        Category otherIncomeA = persistCategory("Other", TransactionType.INCOME, userA);
        Category otherExpenseA = persistCategory("Other", TransactionType.EXPENSE, userA);
        persistTransaction("30.00", DAY_1, otherIncomeA);
        persistTransaction("12.00", DAY_1, otherExpenseA);
        flushAndClear();

        assertThat(sumDecember(userA)).containsExactly(
                total(otherExpenseA, "12.00"),
                total(otherIncomeA, "30.00"));
    }

    @Test
    void returnsEmptyForUserWithoutTransactionsEvenWhenAnotherUserHasThem() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistTransaction("20.00", DAY_1, foodB);
        flushAndClear();

        assertThat(sumDecember(userA)).isEmpty();
        // The period really has data: A gets nothing because of the user filter
        assertThat(sumDecember(userB)).containsExactly(total(foodB, "20.00"));
    }

    @Test
    void returnsEmptyForNullUserId() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("10.00", DAY_1, foodA);
        flushAndClear();

        // "user_id = null" is never true in SQL: a missing user must not see everyone's data
        assertThat(transactionRepository.sumByCategoryByUserId(null, DAY_1, DEC_31)).isEmpty();
    }

    @Test
    void neverMixesTheTotalsOfTwoUsers() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        // Same category names and same dates; only the amounts differ
        persistTransaction("10.00", DAY_1, foodA);
        persistTransaction("5.50", DAY_5, foodA);
        persistTransaction("1000.00", DAY_5, salaryA);
        persistTransaction("70.00", DAY_1, foodB);
        persistTransaction("0.25", DAY_5, foodB);
        persistTransaction("3000.00", DAY_5, salaryB);
        flushAndClear();

        assertThat(sumDecember(userA)).containsExactly(total(foodA, "15.50"), total(salaryA, "1000.00"));
        assertThat(sumDecember(userB)).containsExactly(total(foodB, "70.25"), total(salaryB, "3000.00"));
    }

    // ---------- sumByMonthByUserId ----------

    @Test
    void sumsIncomeAndExpenseOfTheSameMonthInOneRow() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("1000.00", DAY_1, salaryA);
        persistTransaction("69.90", DAY_5, foodA);
        flushAndClear();

        assertThatMonths(userA, DAY_1, DEC_31).containsExactly(month("2026-12", "1000.00", "69.90"));
    }

    @Test
    void sumsRepeatedIncomesAndRepeatedExpensesOfTheSameMonthEveryTime() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // SUM(DISTINCT ...) would count each repeated amount only once: 500.00 and 10.00
        persistTransaction("500.00", DAY_1, salaryA);
        persistTransaction("500.00", DAY_5, salaryA);
        persistTransaction("10.00", DAY_1, foodA);
        persistTransaction("10.00", DAY_5, foodA);
        flushAndClear();

        assertThatMonths(userA, DAY_1, DEC_31).containsExactly(month("2026-12", "1000.00", "20.00"));
    }

    @Test
    void sumsTheMonthWithExactCents() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // 0.10 + 0.20 + 0.70 would not be exact with double
        for (Category category : List.of(salaryA, foodA)) {
            persistTransaction("0.10", DAY_1, category);
            persistTransaction("0.20", DAY_5, category);
            persistTransaction("0.70", DAY_5, category);
        }
        flushAndClear();

        assertThatMonths(userA, DAY_1, DEC_31).containsExactly(month("2026-12", "1.00", "1.00"));
    }

    @Test
    void sumsAllTheCategoriesOfTheSameTypeInTheMonth() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category freelanceA = persistCategory("Freelance", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category travelA = persistCategory("Travel", TransactionType.EXPENSE, userA);
        persistTransaction("1000.00", DAY_1, salaryA);
        persistTransaction("200.00", DAY_5, freelanceA);
        persistTransaction("30.00", DAY_1, foodA);
        persistTransaction("4.00", DAY_5, travelA);
        flushAndClear();

        assertThatMonths(userA, DAY_1, DEC_31).containsExactly(month("2026-12", "1200.00", "34.00"));
    }

    @Test
    void keepsTheSameMonthOfDifferentYearsApartWithTheOldestYearFirst() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // Saved newest first. January 2026 also proves that the year is ordered before the month
        persistTransaction("4.00", DAY_1, foodA);
        persistTransaction("2.00", LocalDate.of(2026, 1, 15), foodA);
        persistTransaction("1.00", LocalDate.of(2025, 12, 15), foodA);
        flushAndClear();

        assertThatMonths(userA, LocalDate.of(2025, 12, 1), DEC_31).containsExactly(
                month("2025-12", "0", "1.00"),
                month("2026-01", "0", "2.00"),
                month("2026-12", "0", "4.00"));
    }

    @Test
    void monthTotalsIncludeTheFirstAndLastDayAndExcludeTheDaysAround() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("1000.00", NOV_30, foodA);
        persistTransaction("1.00", DAY_1, foodA);
        persistTransaction("20.00", DEC_31, foodA);
        persistTransaction("300.00", JAN_1, foodA);
        flushAndClear();

        assertThatMonths(userA, DAY_1, DEC_31).containsExactly(month("2026-12", "0", "21.00"));
    }

    @Test
    void returnsZeroAndNeverNullForTheTypeMissingInTheMonth() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("50.00", NOV_30, foodA);
        persistTransaction("80.00", DAY_1, salaryA);
        flushAndClear();

        assertThatMonths(userA, NOV_30, DEC_31).containsExactly(
                month("2026-11", "0", "50.00"),
                month("2026-12", "80.00", "0"));
    }

    @Test
    void hasNoRowForAMonthWithoutTransactions() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("5.00", NOV_30, foodA);
        persistTransaction("7.00", JAN_1, foodA);
        flushAndClear();

        // December is in the period but has no row: GROUP BY only creates groups from existing rows
        assertThatMonths(userA, NOV_30, JAN_1).containsExactly(
                month("2026-11", "0", "5.00"),
                month("2027-01", "0", "7.00"));
    }

    @Test
    void returnsNoMonthsForUserWithoutTransactionsEvenWhenAnotherUserHasThem() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistTransaction("20.00", DAY_1, foodB);
        flushAndClear();

        assertThatMonths(userA, DAY_1, DEC_31).isEmpty();
        // The period really has data: A gets nothing because of the user filter
        assertThatMonths(userB, DAY_1, DEC_31).containsExactly(month("2026-12", "0", "20.00"));
    }

    @Test
    void returnsNoMonthsForNullUserId() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("10.00", DAY_1, foodA);
        flushAndClear();

        assertThat(transactionRepository.sumByMonthByUserId(null, DAY_1, DEC_31)).isEmpty();
    }

    @Test
    void neverMixesTheMonthsOfTwoUsers() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        // Same months and dates; only the amounts differ
        persistTransaction("100.00", NOV_30, salaryA);
        persistTransaction("10.00", NOV_30, foodA);
        persistTransaction("200.00", DAY_1, salaryA);
        persistTransaction("20.00", DAY_1, foodA);
        persistTransaction("3000.00", NOV_30, salaryB);
        persistTransaction("0.30", NOV_30, foodB);
        persistTransaction("4000.00", DAY_1, salaryB);
        persistTransaction("0.40", DAY_1, foodB);
        flushAndClear();

        assertThatMonths(userA, NOV_30, DEC_31).containsExactly(
                month("2026-11", "100.00", "10.00"),
                month("2026-12", "200.00", "20.00"));
        assertThatMonths(userB, NOV_30, DEC_31).containsExactly(
                month("2026-11", "3000.00", "0.30"),
                month("2026-12", "4000.00", "0.40"));
    }

    // ---------- sumByDayByUserId ----------

    @Test
    void sumsIncomeAndExpenseOfTheSameDayInOneRow() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("1000.00", DAY_1, salaryA);
        persistTransaction("69.90", DAY_1, foodA);
        flushAndClear();

        assertThatDays(userA, DAY_1, DEC_31).containsExactly(day("2026-12-01", "1000.00", "69.90"));
    }

    @Test
    void sumsRepeatedIncomesAndRepeatedExpensesOfTheSameDayEveryTime() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // SUM(DISTINCT ...) would count each repeated amount only once: 500.00 and 10.00
        persistTransaction("500.00", DAY_1, salaryA);
        persistTransaction("500.00", DAY_1, salaryA);
        persistTransaction("10.00", DAY_1, foodA);
        persistTransaction("10.00", DAY_1, foodA);
        flushAndClear();

        assertThatDays(userA, DAY_1, DEC_31).containsExactly(day("2026-12-01", "1000.00", "20.00"));
    }

    @Test
    void sumsTheDayWithExactCents() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // 0.10 + 0.20 + 0.70 would not be exact with double
        for (Category category : List.of(salaryA, foodA)) {
            persistTransaction("0.10", DAY_1, category);
            persistTransaction("0.20", DAY_1, category);
            persistTransaction("0.70", DAY_1, category);
        }
        flushAndClear();

        assertThatDays(userA, DAY_1, DEC_31).containsExactly(day("2026-12-01", "1.00", "1.00"));
    }

    @Test
    void sumsAllTheCategoriesOfTheSameTypeInTheDay() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category freelanceA = persistCategory("Freelance", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category travelA = persistCategory("Travel", TransactionType.EXPENSE, userA);
        persistTransaction("1000.00", DAY_1, salaryA);
        persistTransaction("200.00", DAY_1, freelanceA);
        persistTransaction("30.00", DAY_1, foodA);
        persistTransaction("4.00", DAY_1, travelA);
        flushAndClear();

        assertThatDays(userA, DAY_1, DEC_31).containsExactly(day("2026-12-01", "1200.00", "34.00"));
    }

    @Test
    void ordersTheDaysAscendingWhateverTheInsertionOrder() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("2.00", DAY_5, foodA);
        persistTransaction("3.00", DEC_31, foodA);
        persistTransaction("1.00", DAY_1, foodA);
        flushAndClear();

        // The days between them are in the period but have no row: GROUP BY only creates groups from existing rows
        assertThatDays(userA, DAY_1, DEC_31).containsExactly(
                day("2026-12-01", "0", "1.00"),
                day("2026-12-05", "0", "2.00"),
                day("2026-12-31", "0", "3.00"));
    }

    @Test
    void keepsTheSameDayOfDifferentMonthsAndYearsApart() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("4.00", DAY_1, foodA);
        persistTransaction("2.00", LocalDate.of(2026, 11, 1), foodA);
        persistTransaction("1.00", LocalDate.of(2025, 12, 1), foodA);
        flushAndClear();

        assertThatDays(userA, LocalDate.of(2025, 12, 1), DAY_1).containsExactly(
                day("2025-12-01", "0", "1.00"),
                day("2026-11-01", "0", "2.00"),
                day("2026-12-01", "0", "4.00"));
    }

    @Test
    void dayTotalsIncludeTheFirstAndLastDayAndExcludeTheDaysAround() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("1000.00", NOV_30, foodA);
        persistTransaction("1.00", DAY_1, foodA);
        persistTransaction("20.00", DEC_31, foodA);
        persistTransaction("300.00", JAN_1, foodA);
        flushAndClear();

        assertThatDays(userA, DAY_1, DEC_31).containsExactly(
                day("2026-12-01", "0", "1.00"),
                day("2026-12-31", "0", "20.00"));
    }

    @Test
    void returnsZeroAndNeverNullForTheTypeMissingInTheDay() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("50.00", DAY_1, foodA);
        persistTransaction("80.00", DAY_5, salaryA);
        flushAndClear();

        assertThatDays(userA, DAY_1, DEC_31).containsExactly(
                day("2026-12-01", "0", "50.00"),
                day("2026-12-05", "80.00", "0"));
    }

    @Test
    void returnsNoDaysForUserWithoutTransactionsEvenWhenAnotherUserHasThem() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistTransaction("20.00", DAY_1, foodB);
        flushAndClear();

        assertThatDays(userA, DAY_1, DEC_31).isEmpty();
        // The period really has data: A gets nothing because of the user filter
        assertThatDays(userB, DAY_1, DEC_31).containsExactly(day("2026-12-01", "0", "20.00"));
    }

    @Test
    void returnsNoDaysForNullUserId() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("10.00", DAY_1, foodA);
        flushAndClear();

        assertThat(transactionRepository.sumByDayByUserId(null, DAY_1, DEC_31)).isEmpty();
    }

    @Test
    void neverMixesTheDaysOfTwoUsers() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        // Same days; only the amounts differ
        persistTransaction("100.00", DAY_1, salaryA);
        persistTransaction("10.00", DAY_1, foodA);
        persistTransaction("200.00", DAY_5, salaryA);
        persistTransaction("20.00", DAY_5, foodA);
        persistTransaction("3000.00", DAY_1, salaryB);
        persistTransaction("0.30", DAY_1, foodB);
        persistTransaction("4000.00", DAY_5, salaryB);
        persistTransaction("0.40", DAY_5, foodB);
        flushAndClear();

        assertThatDays(userA, DAY_1, DEC_31).containsExactly(
                day("2026-12-01", "100.00", "10.00"),
                day("2026-12-05", "200.00", "20.00"));
        assertThatDays(userB, DAY_1, DEC_31).containsExactly(
                day("2026-12-01", "3000.00", "0.30"),
                day("2026-12-05", "4000.00", "0.40"));
    }

    // ---------- calculateBalanceBeforeDateByUserId ----------

    @Test
    void balanceBeforeDateAddsIncomesAndSubtractsExpenses() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("1000.00", NOV_30, salaryA);
        persistTransaction("69.90", NOV_30, foodA);
        flushAndClear();

        assertThat(balanceBefore(userA, DAY_1)).isEqualByComparingTo("930.10");
    }

    @Test
    void balanceBeforeDateCanBeNegative() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistTransaction("10.00", NOV_30, salaryA);
        persistTransaction("69.90", NOV_30, foodA);
        flushAndClear();

        assertThat(balanceBefore(userA, DAY_1)).isEqualByComparingTo("-59.90");
    }

    @Test
    void balanceBeforeDateCountsRepeatedIncomesAndRepeatedExpensesEveryTime() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        // SUM(DISTINCT ...) would return 500.00 - 10.00 = 490.00
        persistTransaction("500.00", NOV_30, salaryA);
        persistTransaction("500.00", NOV_30, salaryA);
        persistTransaction("10.00", NOV_30, foodA);
        persistTransaction("10.00", NOV_30, foodA);
        flushAndClear();

        assertThat(balanceBefore(userA, DAY_1)).isEqualByComparingTo("980.00");
    }

    @Test
    void balanceBeforeDateIncludesTheDayBeforeAndExcludesTheDateItselfAndLaterDates() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        // Each amount uses its own digit, so a wrong balance shows which day was wrongly added or left out
        persistTransaction("4000.00", LocalDate.of(2025, 1, 15), salaryA);
        persistTransaction("1.00", NOV_30, salaryA);
        persistTransaction("20.00", DAY_1, salaryA);
        persistTransaction("300.00", DAY_5, salaryA);
        flushAndClear();

        assertThat(balanceBefore(userA, DAY_1)).isEqualByComparingTo("4001.00");
    }

    @Test
    void balanceBeforeDateIsZeroAndNeverNullWithoutPreviousTransactions() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        persistTransaction("20.00", DAY_1, salaryA);
        persistTransaction("300.00", DAY_5, salaryA);
        flushAndClear();

        // No row matches, so SUM alone would return null: the COALESCE turns it into zero
        assertThat(balanceBefore(userA, DAY_1)).isNotNull().isEqualByComparingTo("0");
    }

    @Test
    void balanceBeforeDateIsZeroForNullUserId() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        persistTransaction("10.00", NOV_30, salaryA);
        flushAndClear();

        assertThat(transactionRepository.calculateBalanceBeforeDateByUserId(null, DAY_1)).isEqualByComparingTo("0");
    }

    @Test
    void balanceBeforeDateNeverMixesTwoUsers() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistTransaction("100.00", NOV_30, salaryA);
        persistTransaction("10.00", NOV_30, foodA);
        persistTransaction("3000.00", NOV_30, salaryB);
        persistTransaction("0.30", NOV_30, foodB);
        flushAndClear();

        assertThat(balanceBefore(userA, DAY_1)).isEqualByComparingTo("90.00");
        assertThat(balanceBefore(userB, DAY_1)).isEqualByComparingTo("2999.70");
    }

    // ---------- helpers ----------

    private List<CategoryTotal> sumDecember(User user) {
        return transactionRepository.sumByCategoryByUserId(user.getId(), DAY_1, DEC_31);
    }

    private static CategoryTotal total(Category category, String total) {
        return new CategoryTotal(category.getId(), category.getName(), category.getType(), new BigDecimal(total));
    }

    private ListAssert<MonthlyTotal> assertThatMonths(User user, LocalDate startDate, LocalDate endDate) {
        return assertThatByValue(transactionRepository.sumByMonthByUserId(user.getId(), startDate, endDate));
    }

    private ListAssert<DailyTotal> assertThatDays(User user, LocalDate startDate, LocalDate endDate) {
        return assertThatByValue(transactionRepository.sumByDayByUserId(user.getId(), startDate, endDate));
    }

    /** Compares every field, with BigDecimal by value: 0 and 0.00 are the same here. */
    private static <T> ListAssert<T> assertThatByValue(List<T> totals) {
        return assertThat(totals)
                .usingRecursiveFieldByFieldElementComparator(RecursiveComparisonConfiguration.builder()
                        .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                        .build());
    }

    private BigDecimal balanceBefore(User user, LocalDate date) {
        return transactionRepository.calculateBalanceBeforeDateByUserId(user.getId(), date);
    }

    private static DailyTotal day(String date, String income, String expense) {
        return new DailyTotal(LocalDate.parse(date), new BigDecimal(income), new BigDecimal(expense));
    }

    private static MonthlyTotal month(String month, String income, String expense) {
        return new MonthlyTotal(YearMonth.parse(month), new BigDecimal(income), new BigDecimal(expense));
    }

    private User persistUser(String name) {
        // email has a UNIQUE constraint and the test runs on the dev database: use a unique value
        User user = new User(name, "user-" + UUID.randomUUID() + "@test.moneypolio.local", "hashed-password");
        entityManager.persist(user);
        return user;
    }

    private Category persistCategory(String name, TransactionType type, User user) {
        Category category = new Category(name, type, user);
        entityManager.persist(category);
        return category;
    }

    /** Type and owner come from the category, so the data is always coherent with docs/database.md. */
    private void persistTransaction(String amount, LocalDate date, Category category) {
        entityManager.persist(new Transaction("Some description", new BigDecimal(amount), category.getType(),
                date, category, category.getUser()));
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
