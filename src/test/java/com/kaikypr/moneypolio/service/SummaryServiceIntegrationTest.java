package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.repository.CategoryTotal;
import com.kaikypr.moneypolio.repository.MonthlyTotal;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for SummaryService against the real PostgreSQL database.
 *
 * "Transaction" is com.kaikypr.moneypolio.entity.Transaction (explicit import above).
 * Data is prepared with the TestEntityManager; the action under test is the service call.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(SummaryService.class)
class SummaryServiceIntegrationTest {

    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);
    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);
    private static final DatePeriod DECEMBER = new DatePeriod(DAY_1, DEC_31);

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private SummaryService summaryService;

    @Test
    void totalsByCategoryReturnsOnlyTheTotalsOfTheUser() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        // Same names and dates for both users; only the amounts differ
        persistTransaction("40.00", DAY_1, foodA);
        persistTransaction("25.50", DEC_31, foodA);
        persistTransaction("1000.00", DAY_1, salaryA);
        persistTransaction("7.00", DAY_1, foodB);
        persistTransaction("0.30", DEC_31, foodB);
        // Outside the period, for both users
        persistTransaction("500.00", NOV_30, foodA);
        persistTransaction("600.00", NOV_30, foodB);
        entityManager.flush();
        entityManager.clear();

        assertThat(summaryService.totalsByCategory(userA.getId(), DECEMBER)).containsExactly(
                total(foodA, "65.50"),
                total(salaryA, "1000.00"));
        assertThat(summaryService.totalsByCategory(userB.getId(), DECEMBER)).containsExactly(
                total(foodB, "7.30"));
    }

    @Test
    void totalsByMonthReturnsOnlyTheMonthsOfTheUserAndZerosWhereOnlyTheOtherHasTransactions() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        // November: only B has transactions
        persistTransaction("300.00", NOV_30, salaryB);
        persistTransaction("0.70", NOV_30, foodB);
        // December: both, with a repeated amount for each one
        persistTransaction("1000.00", DAY_1, salaryA);
        persistTransaction("25.50", DAY_1, foodA);
        persistTransaction("25.50", DEC_31, foodA);
        persistTransaction("7.00", DAY_1, foodB);
        persistTransaction("7.00", DEC_31, foodB);
        // Outside the period, for both users
        persistTransaction("5000.00", LocalDate.of(2026, 10, 31), salaryA);
        persistTransaction("6000.00", LocalDate.of(2027, 1, 1), salaryB);
        entityManager.flush();
        entityManager.clear();

        MonthPeriod novemberToDecember = new MonthPeriod(YearMonth.of(2026, 11), YearMonth.of(2026, 12));

        assertThatMonths(userA, novemberToDecember).containsExactly(
                month("2026-11", "0", "0"),
                month("2026-12", "1000.00", "51.00"));
        assertThatMonths(userB, novemberToDecember).containsExactly(
                month("2026-11", "300.00", "0.70"),
                month("2026-12", "0", "14.00"));
    }

    /** Compares every field, with BigDecimal by value: 0 and 0.00 are the same here. */
    private ListAssert<MonthlyTotal> assertThatMonths(User user, MonthPeriod period) {
        return assertThat(summaryService.totalsByMonth(user.getId(), period))
                .usingRecursiveFieldByFieldElementComparator(RecursiveComparisonConfiguration.builder()
                        .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                        .build());
    }

    private static MonthlyTotal month(String month, String income, String expense) {
        return new MonthlyTotal(YearMonth.parse(month), new BigDecimal(income), new BigDecimal(expense));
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
}
