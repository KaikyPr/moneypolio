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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Repository test for the summary queries of TransactionRepository against the real PostgreSQL database.
 *
 * "Transaction" is com.kaikypr.moneypolio.entity.Transaction (explicit import above).
 * Totals are compared with new BigDecimal("...") by equals, so the test also checks the scale:
 * a SUM of NUMERIC(12,2) comes back with 2 decimals.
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

    // ---------- helpers ----------

    private List<CategoryTotal> sumDecember(User user) {
        return transactionRepository.sumByCategoryByUserId(user.getId(), DAY_1, DEC_31);
    }

    private static CategoryTotal total(Category category, String total) {
        return new CategoryTotal(category.getId(), category.getName(), category.getType(), new BigDecimal(total));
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
