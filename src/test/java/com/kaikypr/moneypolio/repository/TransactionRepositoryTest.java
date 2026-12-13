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
