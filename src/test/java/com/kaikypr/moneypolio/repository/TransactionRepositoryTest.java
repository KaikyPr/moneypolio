package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Repository test for TransactionRepository against the real PostgreSQL database.
 *
 * "Transaction" is com.kaikypr.moneypolio.entity.Transaction (explicit import above).
 * Never import org.hibernate.Transaction here.
 *
 * Every query test creates data for two users (A and B) and checks that A never sees B's data.
 * Data is coherent with docs/database.md: the transaction type matches the category type and
 * the category belongs to the same user as the transaction.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
class TransactionRepositoryTest {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY_5 = LocalDate.of(2026, 12, 5);
    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);
    private static final LocalDate JAN_1 = LocalDate.of(2027, 1, 1);

    private static final Sort BY_DATE = Sort.by(Sort.Order.desc("date"), Sort.Order.desc("id"));
    private static final Sort BY_AMOUNT = Sort.by(
            Sort.Order.desc("amount"), Sort.Order.desc("date"), Sort.Order.desc("id"));

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private TransactionRepository transactionRepository;

    // ---------- findByIdAndUserId ----------

    @Test
    void findByIdAndUserIdReturnsTransactionForItsOwner() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction txA = persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("Supermarket", "99.99", DAY_1, foodB, userB);
        flushAndClear();

        Optional<Transaction> result = transactionRepository.findByIdAndUserId(txA.getId(), userA.getId());

        assertThat(result).isPresent();
        Transaction found = result.get();
        assertThat(found).isNotSameAs(txA);
        assertThat(found.getId()).isEqualTo(txA.getId());
        assertThat(found.getDescription()).isEqualTo("Supermarket");
        assertThat(found.getAmount()).isEqualByComparingTo("10.50");
        assertThat(found.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(found.getDate()).isEqualTo(DAY_1);
        assertThat(found.getUser().getId()).isEqualTo(userA.getId());
        assertThat(found.getCategory().getId()).isEqualTo(foodA.getId());
    }

    @Test
    void findByIdAndUserIdReturnsEmptyForAnotherUser() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction txB = persistExpense("Supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        Optional<Transaction> result = transactionRepository.findByIdAndUserId(txB.getId(), userA.getId());

        assertThat(result).isEmpty();
    }

    @Test
    void findByIdAndUserIdReturnsEmptyWhenIdDoesNotExist() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction txA = persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("Supermarket", "20.00", DAY_1, foodB, userB);
        flushAndClear();

        // IDENTITY values only grow, so (existing id + 1_000_000) is never assigned inside this test
        Optional<Transaction> result = transactionRepository.findByIdAndUserId(
                txA.getId() + 1_000_000L, userA.getId());

        assertThat(result).isEmpty();
    }

    // ---------- findByUserIdOrderByDateDescIdDesc ----------

    @Test
    void listReturnsOnlyTheUsersTransactionsByDateDescThenIdDesc() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);

        Transaction oldest = persistExpense("Bakery", "5.00", LocalDate.of(2026, 11, 30), foodA, userA);
        Transaction day1 = persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        // Two transactions on the same day: the one inserted later has the bigger id and comes first
        Transaction day5First = persistIncome("Salary", "3500.00", DAY_5, salaryA, userA);
        Transaction day5Second = persistExpense("Bus", "4.40", DAY_5, foodA, userA);
        // B has the most recent transaction of all: it must not appear in A's list
        Transaction txB = persistExpense("B only", "1.00", LocalDate.of(2026, 12, 31), foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findByUserIdOrderByDateDescIdDesc(userA.getId());

        assertThat(day5Second.getId()).isGreaterThan(day5First.getId());
        assertThat(result)
                .extracting(Transaction::getId)
                .containsExactly(day5Second.getId(), day5First.getId(), day1.getId(), oldest.getId())
                .doesNotContain(txB.getId());
        assertThat(result).allSatisfy(t -> assertThat(t.getUser().getId()).isEqualTo(userA.getId()));
    }

    @Test
    void listReturnsEmptyForUserWithoutTransactions() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        // A has a category but no transactions
        persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findByUserIdOrderByDateDescIdDesc(userA.getId());

        assertThat(result).isNotNull().isEmpty();
    }

    // ---------- findFilteredByUserId ----------

    @Test
    void filteredWithoutFiltersReturnsAllTheUsersTransactionsByDateDescThenIdDesc() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction oldest = persistExpense("Bakery", "5.00", NOV_30, foodA, userA);
        Transaction day1 = persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        // Same day: the one inserted later has the bigger id and comes first
        Transaction day5First = persistIncome("Salary", "3500.00", DAY_5, salaryA, userA);
        Transaction day5Second = persistExpense("Bus", "4.40", DAY_5, foodA, userA);
        persistExpense("B only", "1.00", DEC_31, foodB, userB);
        flushAndClear();

        // Every filter is null, so every filter is ignored and only the user restriction applies
        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), null, null, null, null, BY_DATE, Limit.unlimited());

        assertThat(day5Second.getId()).isGreaterThan(day5First.getId());
        assertExactlyInOrder(result, userA, day5Second, day5First, day1, oldest);
    }

    @Test
    void filteredWithNullUserIdReturnsEmpty() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("B supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        // Unlike the filters, a null userId must never mean "all users". This fails if someone changes
        // the condition to (:userId IS NULL OR t.user.id = :userId)
        List<Transaction> result = transactionRepository.findFilteredByUserId(
                null, null, null, null, null, BY_DATE, Limit.unlimited());

        assertThat(result).isNotNull().isEmpty();
    }

    @Test
    void filteredByPeriodIncludesBothBoundaries() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Day before", "1.00", NOV_30, foodA, userA);
        Transaction firstDay = persistExpense("First day", "2.00", DAY_1, foodA, userA);
        Transaction lastDay = persistExpense("Last day", "3.00", DEC_31, foodA, userA);
        persistExpense("Day after", "4.00", JAN_1, foodA, userA);
        persistExpense("B in period", "5.00", DAY_5, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), DAY_1, DEC_31, null, null, BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, userA, lastDay, firstDay);
    }

    @Test
    void filteredByStartDateOnlyHasNoUpperBound() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Before", "1.00", NOV_30, foodA, userA);
        Transaction onStart = persistExpense("On start", "2.00", DAY_1, foodA, userA);
        Transaction after = persistExpense("After", "3.00", JAN_1, foodA, userA);
        persistExpense("B after start", "4.00", DAY_5, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), DAY_1, null, null, null, BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, userA, after, onStart);
    }

    @Test
    void filteredByEndDateOnlyHasNoLowerBound() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction before = persistExpense("Before", "1.00", NOV_30, foodA, userA);
        Transaction onEnd = persistExpense("On end", "2.00", DAY_1, foodA, userA);
        persistExpense("After", "3.00", DAY_5, foodA, userA);
        persistExpense("B before end", "4.00", NOV_30, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), null, DAY_1, null, null, BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, userA, onEnd, before);
    }

    @Test
    void filteredBySameStartAndEndDateReturnsOnlyThatDay() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Day before", "1.00", DAY_5.minusDays(1), foodA, userA);
        Transaction first = persistExpense("That day 1", "2.00", DAY_5, foodA, userA);
        Transaction second = persistExpense("That day 2", "3.00", DAY_5, foodA, userA);
        persistExpense("Day after", "4.00", DAY_5.plusDays(1), foodA, userA);
        persistExpense("B that day", "5.00", DAY_5, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), DAY_5, DAY_5, null, null, BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, userA, second, first);
    }

    @Test
    void filteredByCategoryReturnsOnlyThatCategory() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category transportA = persistCategory("Transport", TransactionType.EXPENSE, userA);
        // Same name and type as A's category, but another row: it must not be mixed with A's
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction older = persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("Bus", "4.40", DAY_5, transportA, userA);
        Transaction newer = persistExpense("Restaurant", "40.00", DAY_5, foodA, userA);
        persistExpense("B supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), null, null, foodA.getId(), null, BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, userA, newer, older);
    }

    @Test
    void filteredByAnotherUsersCategoryReturnsEmpty() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        Transaction txB = persistExpense("B supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        List<Transaction> resultA = transactionRepository.findFilteredByUserId(
                userA.getId(), null, null, foodB.getId(), null, BY_DATE, Limit.unlimited());
        List<Transaction> resultB = transactionRepository.findFilteredByUserId(
                userB.getId(), null, null, foodB.getId(), null, BY_DATE, Limit.unlimited());

        assertThat(resultA).isNotNull().isEmpty();
        // The category really has data: A gets nothing because of the user filter
        assertExactlyInOrder(resultB, userB, txB);
    }

    @Test
    void filteredByNonexistentCategoryReturnsEmpty() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("B supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        // IDENTITY values only grow, so (existing id + 1_000_000) is never assigned inside this test
        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), null, null, foodB.getId() + 1_000_000L, null, BY_DATE, Limit.unlimited());

        assertThat(result).isNotNull().isEmpty();
    }

    @Test
    void filteredByTypeReturnsOnlyThatType() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        Transaction expense1 = persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        Transaction income1 = persistIncome("Salary", "3500.00", DAY_1, salaryA, userA);
        Transaction expense2 = persistExpense("Restaurant", "40.00", DAY_5, foodA, userA);
        Transaction income2 = persistIncome("Bonus", "500.00", DAY_5, salaryA, userA);
        persistExpense("B supermarket", "10.50", DAY_1, foodB, userB);
        persistIncome("B salary", "9000.00", DAY_1, salaryB, userB);
        flushAndClear();

        List<Transaction> expenses = transactionRepository.findFilteredByUserId(
                userA.getId(), null, null, null, TransactionType.EXPENSE, BY_DATE, Limit.unlimited());
        List<Transaction> incomes = transactionRepository.findFilteredByUserId(
                userA.getId(), null, null, null, TransactionType.INCOME, BY_DATE, Limit.unlimited());

        assertExactlyInOrder(expenses, userA, expense2, expense1);
        assertExactlyInOrder(incomes, userA, income2, income1);
    }

    @Test
    void combinedFiltersAreJoinedWithAnd() {
        FilterScenario s = persistFilterScenario();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                s.userA().getId(), DAY_1, DEC_31, s.foodA().getId(), TransactionType.EXPENSE,
                BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, s.userA(), s.matchesAll());
    }

    // The next four tests leave exactly one filter null, to prove that a null filter is ignored while the
    // others still apply. They also fill in at least one date: without the CAST in the query, PostgreSQL
    // failed with "could not determine data type of parameter" when a date was filled in, not when it was null.

    @Test
    void filteredWithOnlyStartDateNull() {
        FilterScenario s = persistFilterScenario();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                s.userA().getId(), null, DEC_31, s.foodA().getId(), TransactionType.EXPENSE,
                BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, s.userA(), s.matchesAll(), s.beforePeriod());
    }

    @Test
    void filteredWithOnlyEndDateNull() {
        FilterScenario s = persistFilterScenario();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                s.userA().getId(), DAY_1, null, s.foodA().getId(), TransactionType.EXPENSE,
                BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, s.userA(), s.afterPeriod(), s.matchesAll());
    }

    @Test
    void filteredWithOnlyCategoryNull() {
        FilterScenario s = persistFilterScenario();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                s.userA().getId(), DAY_1, DEC_31, null, TransactionType.EXPENSE,
                BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, s.userA(), s.otherCategory(), s.matchesAll());
    }

    @Test
    void filteredWithOnlyTypeNull() {
        FilterScenario s = persistFilterScenario();

        // A category has a single type, so the income category is the one that shows the type is not filtered
        List<Transaction> result = transactionRepository.findFilteredByUserId(
                s.userA().getId(), DAY_1, DEC_31, s.salaryA().getId(), null,
                BY_DATE, Limit.unlimited());

        assertExactlyInOrder(result, s.userA(), s.otherType());
    }

    @Test
    void sortByAmountBreaksTiesByDateDescThenIdDesc() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction sameDayFirst = persistExpense("30 same day 1", "30.00", DAY_1, foodA, userA);
        Transaction sameDaySecond = persistExpense("30 same day 2", "30.00", DAY_1, foodA, userA);
        // The newer date is inserted first (smaller id): date must win over id
        Transaction newerDate = persistExpense("50 newer", "50.00", DAY_5, foodA, userA);
        Transaction olderDate = persistExpense("50 older", "50.00", DAY_1, foodA, userA);
        Transaction biggest = persistExpense("100", "100.00", NOV_30, foodA, userA);
        persistExpense("B 50", "50.00", DAY_5, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), null, null, null, null, BY_AMOUNT, Limit.unlimited());

        assertThat(sameDaySecond.getId()).isGreaterThan(sameDayFirst.getId());
        assertThat(olderDate.getId()).isGreaterThan(newerDate.getId());
        assertExactlyInOrder(result, userA, biggest, newerDate, olderDate, sameDaySecond, sameDayFirst);
    }

    @Test
    void limitIsAppliedAfterTheSort() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Small", "10.00", DAY_1, foodA, userA);
        persistExpense("Smaller", "5.00", DAY_1, foodA, userA);
        Transaction biggest = persistExpense("Biggest", "90.00", DAY_1, foodA, userA);
        persistExpense("Medium", "20.00", DAY_1, foodA, userA);
        Transaction second = persistExpense("Second", "80.00", DAY_1, foodA, userA);
        persistExpense("B huge", "999.00", DAY_1, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), null, null, null, null, BY_AMOUNT, Limit.of(2));

        assertExactlyInOrder(result, userA, biggest, second);
    }

    @Test
    void returnsTheFiveBiggestExpensesOfTheMonth() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category transportA = persistCategory("Transport", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        // Seven expenses in December, out of amount order and in two categories
        Transaction third = persistExpense("Third", "300.00", DAY_1, foodA, userA);
        persistExpense("Seventh", "10.00", DAY_5, foodA, userA);
        Transaction first = persistExpense("First", "500.00", DAY_5, transportA, userA);
        Transaction fifth = persistExpense("Fifth", "100.00", DEC_31, foodA, userA);
        persistExpense("Sixth", "50.00", DAY_1, transportA, userA);
        Transaction second = persistExpense("Second", "400.00", DEC_31, foodA, userA);
        Transaction fourth = persistExpense("Fourth", "200.00", DAY_5, foodA, userA);
        // Bigger than all of them, but each one is excluded by one filter
        persistExpense("November 1", "800.00", NOV_30, foodA, userA);
        persistExpense("November 2", "900.00", LocalDate.of(2026, 11, 15), foodA, userA);
        persistIncome("Salary", "3500.00", DAY_5, salaryA, userA);
        persistExpense("B biggest", "9999.00", DAY_5, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionRepository.findFilteredByUserId(
                userA.getId(), DAY_1, DEC_31, null, TransactionType.EXPENSE, BY_AMOUNT, Limit.of(5));

        assertExactlyInOrder(result, userA, first, second, third, fourth, fifth);
    }

    // ---------- existsByUserIdAndCategoryId ----------

    @Test
    void existsReturnsTrueWhenCategoryHasTransactions() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("Supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        assertThat(transactionRepository.existsByUserIdAndCategoryId(userA.getId(), foodA.getId())).isTrue();
    }

    @Test
    void existsReturnsFalseForCategoryWithoutTransactions() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category emptyA = persistCategory("Travel", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("Supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        assertThat(transactionRepository.existsByUserIdAndCategoryId(userA.getId(), emptyA.getId())).isFalse();
    }

    @Test
    void existsReturnsFalseForAnotherUsersIdWithACategoryOfA() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("Supermarket", "10.50", DAY_1, foodB, userB);
        flushAndClear();

        assertThat(transactionRepository.existsByUserIdAndCategoryId(userB.getId(), foodA.getId())).isFalse();
    }

    // ---------- calculateBalanceByUserId ----------

    @Test
    void balanceIsZeroAndNotNullForUserWithoutTransactions() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        persistIncome("Salary", "1000.00", DAY_1, salaryB, userB);
        flushAndClear();

        // Assigning to BigDecimal forces the cast: a ClassCastException here means COALESCE returned Integer
        BigDecimal balance = transactionRepository.calculateBalanceByUserId(userA.getId());

        assertThat(balance).isNotNull().isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void balanceIsIncomesMinusExpensesExactly() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category transportA = persistCategory("Transport", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistIncome("Salary", "3500.00", DAY_1, salaryA, userA);
        persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("Bus", "4.40", DAY_5, transportA, userA);
        persistExpense("B expense", "777.77", DAY_1, foodB, userB);
        flushAndClear();

        BigDecimal balance = transactionRepository.calculateBalanceByUserId(userA.getId());

        // 3500.00 - 10.50 - 4.40 = 3485.10
        assertThat(balance).isEqualByComparingTo("3485.10");
    }

    @Test
    void balanceIsNegativeForUserWithOnlyExpenses() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        persistExpense("Supermarket", "10.50", DAY_1, foodA, userA);
        persistExpense("Restaurant", "40.00", DAY_5, foodA, userA);
        persistIncome("Salary", "5000.00", DAY_1, salaryB, userB);
        flushAndClear();

        BigDecimal balance = transactionRepository.calculateBalanceByUserId(userA.getId());

        assertThat(balance).isEqualByComparingTo("-50.50");
        assertThat(balance.signum()).isNegative();
    }

    @Test
    void transactionsOfAnotherUserDoNotChangeTheBalance() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistIncome("Salary", "100.00", DAY_1, salaryA, userA);
        flushAndClear();

        BigDecimal before = transactionRepository.calculateBalanceByUserId(userA.getId());

        // B gets income and expenses; A's balance must stay the same
        persistIncome("B salary", "9000.00", DAY_1, entityManager.find(Category.class, salaryB.getId()),
                entityManager.find(User.class, userB.getId()));
        persistExpense("B rent", "1234.56", DAY_5, entityManager.find(Category.class, foodB.getId()),
                entityManager.find(User.class, userB.getId()));
        flushAndClear();

        BigDecimal after = transactionRepository.calculateBalanceByUserId(userA.getId());
        BigDecimal balanceB = transactionRepository.calculateBalanceByUserId(userB.getId());

        assertThat(before).isEqualByComparingTo("100.00");
        assertThat(after).isEqualByComparingTo("100.00");
        assertThat(balanceB).isEqualByComparingTo("7765.44");
    }

    @Test
    void balanceSumsDecimalsExactly() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        persistIncome("Cents 1", "0.10", DAY_1, salaryA, userA);
        persistIncome("Cents 2", "0.20", DAY_1, salaryA, userA);
        persistIncome("B cents", "0.05", DAY_1, salaryB, userB);
        flushAndClear();

        BigDecimal balance = transactionRepository.calculateBalanceByUserId(userA.getId());

        // With double this would be 0.30000000000000004
        assertThat(balance).isEqualByComparingTo("0.30");
    }

    // ---------- helpers ----------

    /** Data for the combined filters: December, expenses, category foodA. Only matchesAll meets all of them. */
    private record FilterScenario(User userA, Category foodA, Category salaryA, Transaction matchesAll,
                                  Transaction beforePeriod, Transaction afterPeriod,
                                  Transaction otherCategory, Transaction otherType) {
    }

    private FilterScenario persistFilterScenario() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category transportA = persistCategory("Transport", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        Transaction matchesAll = persistExpense("Matches all", "10.00", DAY_1, foodA, userA);
        Transaction beforePeriod = persistExpense("Before period", "20.00", NOV_30, foodA, userA);
        Transaction afterPeriod = persistExpense("After period", "30.00", JAN_1, foodA, userA);
        Transaction otherCategory = persistExpense("Other category", "40.00", DAY_5, transportA, userA);
        Transaction otherType = persistIncome("Other type", "50.00", DAY_5, salaryA, userA);
        // A category belongs to one user, so B matches the period and the type, in B's own categories
        persistExpense("B expense", "10.00", DAY_1, foodB, userB);
        persistIncome("B income", "50.00", DAY_5, salaryB, userB);
        flushAndClear();
        return new FilterScenario(userA, foodA, salaryA, matchesAll, beforePeriod, afterPeriod,
                otherCategory, otherType);
    }

    private void assertExactlyInOrder(List<Transaction> result, User owner, Transaction... expected) {
        assertThat(result)
                .extracting(Transaction::getId)
                .containsExactly(Arrays.stream(expected).map(Transaction::getId).toArray(Long[]::new));
        assertThat(result).allSatisfy(t -> assertThat(t.getUser().getId()).isEqualTo(owner.getId()));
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

    private Transaction persistIncome(String description, String amount, LocalDate date,
                                      Category category, User user) {
        return persistTransaction(description, amount, TransactionType.INCOME, date, category, user);
    }

    private Transaction persistExpense(String description, String amount, LocalDate date,
                                       Category category, User user) {
        return persistTransaction(description, amount, TransactionType.EXPENSE, date, category, user);
    }

    private Transaction persistTransaction(String description, String amount, TransactionType type,
                                           LocalDate date, Category category, User user) {
        // Guard: keep the test data coherent with the business rules in docs/database.md
        assertThat(category.getType()).as("transaction type must match category type").isEqualTo(type);
        assertThat(category.getUser().getId()).as("category must belong to the same user")
                .isEqualTo(user.getId());
        Transaction transaction = new Transaction(description, new BigDecimal(amount), type, date, category, user);
        entityManager.persist(transaction);
        return transaction;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
