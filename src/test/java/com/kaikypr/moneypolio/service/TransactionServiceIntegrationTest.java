package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.ResourceNotFoundException;
import com.kaikypr.moneypolio.exception.TransactionTypeMismatchException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration test for TransactionService against the real PostgreSQL database.
 *
 * "Transaction" is com.kaikypr.moneypolio.entity.Transaction (explicit import above).
 * Data is prepared with the TestEntityManager; the action under test is the service call.
 * flush() + clear() before checking forces a real SELECT instead of a first-level cache hit.
 * Every test that involves isolation has two users, A and B, and checks that B's data is intact.
 * None of these error paths violates a database constraint (the service rejects the input first),
 * so the database can still be read after the exception.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({CategoryService.class, TransactionService.class})
class TransactionServiceIntegrationTest {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY_5 = LocalDate.of(2026, 12, 5);
    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private TransactionRepository transactionRepository;

    // ---------- create ----------

    @Test
    void createPersistsTransactionWithOwnCategoryAndOwner() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        Transaction created = transactionService.create(userA.getId(),
                command("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodA));
        flushAndClear();

        assertThat(created.getId()).isNotNull();
        Transaction reloaded = entityManager.find(Transaction.class, created.getId());
        assertThat(reloaded.getDescription()).isEqualTo("Supermarket");
        assertThat(reloaded.getAmount()).isEqualByComparingTo("10.50");
        assertThat(reloaded.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(reloaded.getDate()).isEqualTo(DAY_1);
        assertThat(reloaded.getCategory().getId()).isEqualTo(foodA.getId());
        assertThat(reloaded.getUser().getId()).isEqualTo(userA.getId());
    }

    @Test
    void createThrowsNotFoundForCategoryOfAnotherUserAndSavesNothing() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        assertThatThrownBy(() -> transactionService.create(userA.getId(),
                command("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodB)))
                .isInstanceOf(ResourceNotFoundException.class);
        flushAndClear();

        assertThat(transactionsOf(userA.getId())).isEmpty();
        assertThat(transactionRepository.existsByUserIdAndCategoryId(userB.getId(), foodB.getId())).isFalse();
    }

    @Test
    void createThrowsNotFoundForMissingCategoryAndSavesNothing() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();
        TransactionCommand command = new TransactionCommand("Supermarket", new BigDecimal("10.50"),
                TransactionType.EXPENSE, DAY_1, foodA.getId() + 1_000_000L);

        assertThatThrownBy(() -> transactionService.create(userA.getId(), command))
                .isInstanceOf(ResourceNotFoundException.class);
        flushAndClear();

        assertThat(transactionsOf(userA.getId())).isEmpty();
    }

    @Test
    void createThrowsTypeMismatchAndSavesNothing() {
        User userA = persistUser("User A");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        flushAndClear();

        assertThatThrownBy(() -> transactionService.create(userA.getId(),
                command("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, salaryA)))
                .isInstanceOf(TransactionTypeMismatchException.class);
        flushAndClear();

        assertThat(transactionsOf(userA.getId())).isEmpty();
    }

    @Test
    void createThrowsUserNotFoundForMissingOwner() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();
        // IDENTITY values only grow, so (existing id + 1_000_000) is never assigned inside this test
        Long missingId = userA.getId() + 1_000_000L;

        assertThatThrownBy(() -> transactionService.create(missingId,
                command("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodA)))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(String.valueOf(missingId));
        flushAndClear();

        assertThat(transactionsOf(missingId)).isEmpty();
        assertThat(transactionsOf(userA.getId())).isEmpty();
    }

    // ---------- list / get ----------

    @Test
    void listReturnsOnlyTheTransactionsOfTheUserNewestFirst() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction oldA = persistTransaction("Old", "1.00", TransactionType.EXPENSE, DAY_1, foodA, userA);
        Transaction newA = persistTransaction("New", "2.00", TransactionType.EXPENSE, DAY_5, foodA, userA);
        persistTransaction("B only", "3.00", TransactionType.EXPENSE, DAY_5, foodB, userB);
        flushAndClear();

        assertThat(transactionService.list(userA.getId(), TransactionFilter.unfiltered()))
                .extracting(Transaction::getId)
                .containsExactly(newA.getId(), oldA.getId());
    }

    @Test
    void listCombinesFiltersSortAndLimitForTheUserOnly() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        // Out of amount order; the biggest one is also the oldest, so ordering by date would fail
        persistTransaction("Small", "10.00", TransactionType.EXPENSE, DAY_5, foodA, userA);
        Transaction biggest = persistTransaction("Biggest", "300.00", TransactionType.EXPENSE, DAY_1, foodA, userA);
        persistTransaction("Medium", "50.00", TransactionType.EXPENSE, DEC_31, foodA, userA);
        Transaction second = persistTransaction("Second", "200.00", TransactionType.EXPENSE, DAY_5, foodA, userA);
        // Bigger than the expected ones, but each is excluded by the period, the type or the user
        persistTransaction("November", "900.00", TransactionType.EXPENSE, NOV_30, foodA, userA);
        persistTransaction("Payday", "3500.00", TransactionType.INCOME, DAY_5, salaryA, userA);
        persistTransaction("B biggest", "9999.00", TransactionType.EXPENSE, DAY_5, foodB, userB);
        flushAndClear();

        List<Transaction> result = transactionService.list(userA.getId(), new TransactionFilter(
                DAY_1, DEC_31, null, TransactionType.EXPENSE, TransactionSort.AMOUNT, 2));

        assertThat(result)
                .extracting(Transaction::getId)
                .containsExactly(biggest.getId(), second.getId());
        assertThat(result).allSatisfy(t -> assertThat(t.getUser().getId()).isEqualTo(userA.getId()));
    }

    @Test
    void listReturnsEmptyForCategoryOfAnotherUser() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodA, userA);
        Transaction txB = persistTransaction("B only", "20.00", TransactionType.EXPENSE, DAY_1, foodB, userB);
        flushAndClear();
        TransactionFilter byCategoryOfB = new TransactionFilter(null, null, foodB.getId(), null, null, null);

        assertThat(transactionService.list(userA.getId(), byCategoryOfB)).isEmpty();
        // The category really has data: A gets nothing because of the user filter
        assertThat(transactionService.list(userB.getId(), byCategoryOfB))
                .extracting(Transaction::getId)
                .containsExactly(txB.getId());
    }

    @Test
    void getReturnsTheOwnTransaction() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Transaction txA = persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodA, userA);
        flushAndClear();

        Transaction found = transactionService.get(userA.getId(), txA.getId());

        assertThat(found.getId()).isEqualTo(txA.getId());
        assertThat(found.getAmount()).isEqualByComparingTo("10.50");
    }

    @Test
    void getThrowsNotFoundForTransactionOfAnotherUser() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction txB = persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodB, userB);
        flushAndClear();

        assertThatThrownBy(() -> transactionService.get(userA.getId(), txB.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------- update ----------

    @Test
    void updateIsWrittenByDirtyCheckingIncludingANewIncomeCategory() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Transaction txA = persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodA, userA);
        flushAndClear();

        transactionService.update(userA.getId(), txA.getId(),
                command("Payday", "2500.00", TransactionType.INCOME, DAY_5, salaryA));
        // No save was called: only dirty checking can produce this UPDATE
        flushAndClear();

        Transaction reloaded = entityManager.find(Transaction.class, txA.getId());
        assertThat(reloaded.getDescription()).isEqualTo("Payday");
        assertThat(reloaded.getAmount()).isEqualByComparingTo("2500.00");
        assertThat(reloaded.getType()).isEqualTo(TransactionType.INCOME);
        assertThat(reloaded.getDate()).isEqualTo(DAY_5);
        assertThat(reloaded.getCategory().getId()).isEqualTo(salaryA.getId());
        assertThat(reloaded.getUser().getId()).isEqualTo(userA.getId());
    }

    @Test
    void updateThrowsNotFoundForCategoryOfAnotherUserAndKeepsTheTransaction() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction txA = persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodA, userA);
        flushAndClear();

        assertThatThrownBy(() -> transactionService.update(userA.getId(), txA.getId(),
                command("Changed", "99.00", TransactionType.EXPENSE, DAY_5, foodB)))
                .isInstanceOf(ResourceNotFoundException.class);
        flushAndClear();

        assertOriginal(txA.getId(), foodA.getId());
        assertThat(transactionRepository.existsByUserIdAndCategoryId(userB.getId(), foodB.getId())).isFalse();
    }

    @Test
    void updateThrowsTypeMismatchAndKeepsTheTransaction() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Transaction txA = persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodA, userA);
        flushAndClear();

        // Switching to INCOME while keeping the EXPENSE category
        assertThatThrownBy(() -> transactionService.update(userA.getId(), txA.getId(),
                command("Changed", "99.00", TransactionType.INCOME, DAY_5, foodA)))
                .isInstanceOf(TransactionTypeMismatchException.class);
        flushAndClear();

        assertOriginal(txA.getId(), foodA.getId());
    }

    @Test
    void updateThrowsNotFoundForTransactionOfAnotherUserAndKeepsIt() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction txB = persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodB, userB);
        flushAndClear();

        assertThatThrownBy(() -> transactionService.update(userA.getId(), txB.getId(),
                command("Hacked", "99.00", TransactionType.EXPENSE, DAY_5, foodA)))
                .isInstanceOf(ResourceNotFoundException.class);
        flushAndClear();

        assertOriginal(txB.getId(), foodB.getId());
        assertThat(entityManager.find(Transaction.class, txB.getId()).getUser().getId()).isEqualTo(userB.getId());
    }

    // ---------- delete ----------

    @Test
    void deleteRemovesTheOwnTransaction() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Transaction txA = persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodA, userA);
        flushAndClear();

        transactionService.delete(userA.getId(), txA.getId());
        flushAndClear();

        assertThat(entityManager.find(Transaction.class, txA.getId())).isNull();
    }

    @Test
    void deleteThrowsNotFoundForTransactionOfAnotherUserAndKeepsIt() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        Transaction txB = persistTransaction("Supermarket", "10.50", TransactionType.EXPENSE, DAY_1, foodB, userB);
        flushAndClear();

        assertThatThrownBy(() -> transactionService.delete(userA.getId(), txB.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        flushAndClear();

        assertThat(entityManager.find(Transaction.class, txB.getId())).isNotNull();
    }

    // ---------- getBalance ----------

    @Test
    void getBalanceIsZeroWithoutTransactionsEvenWhenAnotherUserHasSome() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        persistTransaction("Payday", "1000.00", TransactionType.INCOME, DAY_1, salaryB, userB);
        flushAndClear();

        BigDecimal balance = transactionService.getBalance(userA.getId());

        assertThat(balance).isNotNull();
        // isEqualByComparingTo ignores the scale: 0 and 0.00 are the same amount
        assertThat(balance).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void getBalanceAddsIncomesSubtractsExpensesAndIgnoresAnotherUser() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category salaryA = persistCategory("Salary", TransactionType.INCOME, userA);
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category salaryB = persistCategory("Salary", TransactionType.INCOME, userB);
        persistTransaction("Payday", "100.00", TransactionType.INCOME, DAY_1, salaryA, userA);
        persistTransaction("Supermarket", "30.25", TransactionType.EXPENSE, DAY_5, foodA, userA);
        persistTransaction("Payday B", "1000.00", TransactionType.INCOME, DAY_1, salaryB, userB);
        flushAndClear();

        assertThat(transactionService.getBalance(userA.getId())).isEqualByComparingTo("69.75");
    }

    // ---------- helpers ----------

    private List<Transaction> transactionsOf(Long userId) {
        return transactionService.list(userId, TransactionFilter.unfiltered());
    }

    private void assertOriginal(Long transactionId, Long categoryId) {
        Transaction reloaded = entityManager.find(Transaction.class, transactionId);
        assertThat(reloaded.getDescription()).isEqualTo("Supermarket");
        assertThat(reloaded.getAmount()).isEqualByComparingTo("10.50");
        assertThat(reloaded.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(reloaded.getDate()).isEqualTo(DAY_1);
        assertThat(reloaded.getCategory().getId()).isEqualTo(categoryId);
    }

    private static TransactionCommand command(String description, String amount, TransactionType type,
                                              LocalDate date, Category category) {
        return new TransactionCommand(description, new BigDecimal(amount), type, date, category.getId());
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

    private Transaction persistTransaction(String description, String amount, TransactionType type,
                                           LocalDate date, Category category, User user) {
        Transaction transaction = new Transaction(description, new BigDecimal(amount), type, date, category, user);
        entityManager.persist(transaction);
        return transaction;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
