package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.CategoryInUseException;
import com.kaikypr.moneypolio.exception.DuplicateCategoryException;
import com.kaikypr.moneypolio.exception.ResourceNotFoundException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.CategoryRepository;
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
import static org.assertj.core.api.Assertions.tuple;

/**
 * Integration test for CategoryService against the real PostgreSQL database.
 *
 * @DataJpaTest loads only the JPA layer; @Import adds the service on top of the real repositories.
 * Data is prepared with the TestEntityManager; the action under test is the service call.
 * flush() + clear() before checking forces a real SELECT instead of a first-level cache hit.
 * @DataJpaTest is transactional: every test is rolled back at the end.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(CategoryService.class)
class CategoryServiceIntegrationTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Test
    void createPersistsCategoryWithNameTypeAndOwner() {
        User userA = persistUser("User A");
        flushAndClear();

        Category created = categoryService.create(userA.getId(), "Food", TransactionType.EXPENSE);
        flushAndClear();

        assertThat(created.getId()).isNotNull();
        Category reloaded = entityManager.find(Category.class, created.getId());
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.getName()).isEqualTo("Food");
        assertThat(reloaded.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(reloaded.getUser().getId()).isEqualTo(userA.getId());
    }

    @Test
    void createThrowsForDuplicateAndDoesNotInsert() {
        User userA = persistUser("User A");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        assertThatThrownBy(() -> categoryService.create(userA.getId(), "Food", TransactionType.EXPENSE))
                .isInstanceOf(DuplicateCategoryException.class);
        flushAndClear();

        // Still only one "Food"/EXPENSE for A
        assertThat(categoryRepository.findByUserIdOrderByNameAscTypeAsc(userA.getId()))
                .extracting(Category::getName, Category::getType)
                .containsExactly(tuple("Food", TransactionType.EXPENSE));
    }

    @Test
    void createAllowsSameNameWithAnotherType() {
        User userA = persistUser("User A");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        Category created = categoryService.create(userA.getId(), "Food", TransactionType.INCOME);
        flushAndClear();

        assertThat(created.getId()).isNotNull();
        assertThat(categoryRepository.findByUserIdOrderByNameAscTypeAsc(userA.getId()))
                .extracting(Category::getName, Category::getType)
                .containsExactly(
                        tuple("Food", TransactionType.EXPENSE),
                        tuple("Food", TransactionType.INCOME));
    }

    @Test
    void createIgnoresCategoriesOfAnotherUser() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category categoryB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        Category created = categoryService.create(userA.getId(), "Food", TransactionType.EXPENSE);
        flushAndClear();

        Category reloaded = entityManager.find(Category.class, created.getId());
        assertThat(reloaded.getUser().getId()).isEqualTo(userA.getId());
        // B's category is untouched and still belongs to B
        List<Category> categoriesOfB = categoryRepository.findByUserIdOrderByNameAscTypeAsc(userB.getId());
        assertThat(categoriesOfB).extracting(Category::getId).containsExactly(categoryB.getId());
    }

    @Test
    void createThrowsWhenUserDoesNotExist() {
        User userA = persistUser("User A");
        flushAndClear();
        // IDENTITY values only grow, so (existing id + 1_000_000) is never assigned inside this test
        Long missingId = userA.getId() + 1_000_000L;

        assertThatThrownBy(() -> categoryService.create(missingId, "Food", TransactionType.EXPENSE))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(String.valueOf(missingId));
        flushAndClear();

        assertThat(categoryRepository.findByUserIdOrderByNameAscTypeAsc(missingId)).isEmpty();
    }

    // ---------- list ----------

    @Test
    void listReturnsOnlyTheCategoriesOfTheUserInOrder() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        persistCategory("Salary", TransactionType.INCOME, userA);
        persistCategory("Food", TransactionType.EXPENSE, userA);
        persistCategory("Aaa only B", TransactionType.EXPENSE, userB);
        flushAndClear();

        assertThat(categoryService.list(userA.getId()))
                .extracting(Category::getName, Category::getType)
                .containsExactly(
                        tuple("Food", TransactionType.EXPENSE),
                        tuple("Salary", TransactionType.INCOME));
    }

    // ---------- get ----------

    @Test
    void getReturnsTheOwnCategory() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        Category found = categoryService.get(userA.getId(), foodA.getId());

        assertThat(found.getId()).isEqualTo(foodA.getId());
        assertThat(found.getName()).isEqualTo("Food");
    }

    @Test
    void getThrowsNotFoundForCategoryOfAnotherUserAndForMissingId() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();
        Long missingId = foodB.getId() + 1_000_000L;

        assertThatThrownBy(() -> categoryService.get(userA.getId(), foodB.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> categoryService.get(userA.getId(), missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------- rename ----------

    @Test
    void renameIsWrittenByDirtyChecking() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        categoryService.rename(userA.getId(), foodA.getId(), "Groceries");
        // No save was called: only dirty checking can produce this UPDATE
        flushAndClear();

        Category reloaded = entityManager.find(Category.class, foodA.getId());
        assertThat(reloaded.getName()).isEqualTo("Groceries");
        assertThat(reloaded.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(reloaded.getUser().getId()).isEqualTo(userA.getId());
    }

    @Test
    void renameToTheCurrentNameWorks() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        Category result = categoryService.rename(userA.getId(), foodA.getId(), "Food");
        flushAndClear();

        assertThat(result.getName()).isEqualTo("Food");
        assertThat(entityManager.find(Category.class, foodA.getId()).getName()).isEqualTo("Food");
    }

    @Test
    void renameAllowsANameThatOnlyAnotherUserHas() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category rentA = persistCategory("Rent", TransactionType.EXPENSE, userA);
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        categoryService.rename(userA.getId(), rentA.getId(), "Food");
        flushAndClear();

        assertThat(entityManager.find(Category.class, rentA.getId()).getName()).isEqualTo("Food");
        assertThat(entityManager.find(Category.class, foodB.getId()).getUser().getId()).isEqualTo(userB.getId());
    }

    @Test
    void renameThrowsDuplicateWhenTheUserAlreadyHasTheName() {
        User userA = persistUser("User A");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        Category rentA = persistCategory("Rent", TransactionType.EXPENSE, userA);
        flushAndClear();

        // The service check fires before any UPDATE: no constraint is violated, so the database can be read after
        assertThatThrownBy(() -> categoryService.rename(userA.getId(), rentA.getId(), "Food"))
                .isInstanceOf(DuplicateCategoryException.class);
        flushAndClear();

        assertThat(entityManager.find(Category.class, rentA.getId()).getName()).isEqualTo("Rent");
    }

    @Test
    void renameThrowsNotFoundForCategoryOfAnotherUserAndKeepsItIntact() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        assertThatThrownBy(() -> categoryService.rename(userA.getId(), foodB.getId(), "Hacked"))
                .isInstanceOf(ResourceNotFoundException.class);
        flushAndClear();

        Category reloaded = entityManager.find(Category.class, foodB.getId());
        assertThat(reloaded.getName()).isEqualTo("Food");
        assertThat(reloaded.getUser().getId()).isEqualTo(userB.getId());
    }

    // ---------- delete ----------

    @Test
    void deleteRemovesACategoryWithoutTransactions() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        categoryService.delete(userA.getId(), foodA.getId());
        flushAndClear();

        assertThat(entityManager.find(Category.class, foodA.getId())).isNull();
    }

    @Test
    void deleteThrowsInUseWhenThePreCheckFindsTransactions() {
        User userA = persistUser("User A");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistExpense(foodA, userA);
        flushAndClear();

        // The pre-check stops the delete before any DELETE is sent: the database can be read after
        assertThatThrownBy(() -> categoryService.delete(userA.getId(), foodA.getId()))
                .isInstanceOf(CategoryInUseException.class);
        flushAndClear();

        assertThat(entityManager.find(Category.class, foodA.getId())).isNotNull();
    }

    @Test
    void deleteThrowsNotFoundForCategoryOfAnotherUserAndKeepsItIntact() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        assertThatThrownBy(() -> categoryService.delete(userA.getId(), foodB.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        flushAndClear();

        assertThat(entityManager.find(Category.class, foodB.getId())).isNotNull();
    }

    @Test
    void deleteTurnsARealForeignKeyViolationIntoCategoryInUse() {
        // Simulates the race the catch exists for: a transaction the pre-check (filtered by A) cannot see.
        // The data is inconsistent on purpose (B's transaction on A's category); the service never creates it.
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category foodA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistExpense(foodA, userB);
        flushAndClear();

        assertThatThrownBy(() -> categoryService.delete(userA.getId(), foodA.getId()))
                .isInstanceOf(CategoryInUseException.class);

        // PostgreSQL aborted the transaction after the violation: no query can run from here on.
        // The test transaction is rolled back at the end, as usual.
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

    private Transaction persistExpense(Category category, User owner) {
        Transaction transaction = new Transaction("Supermarket", new BigDecimal("10.00"), TransactionType.EXPENSE,
                LocalDate.of(2026, 12, 1), category, owner);
        entityManager.persist(transaction);
        return transaction;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
