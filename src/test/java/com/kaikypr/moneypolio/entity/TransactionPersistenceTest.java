package com.kaikypr.moneypolio.entity;

import jakarta.persistence.PersistenceException;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Persistence test for the Transaction entity against the real PostgreSQL database.
 *
 * Note: this class lives in the same package as the entity, so "Transaction" resolves to
 * com.kaikypr.moneypolio.entity.Transaction. Never import org.hibernate.Transaction here.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
class TransactionPersistenceTest {

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void shouldPersistAndReloadTransaction() {
        User user = persistUser();
        Category category = persistCategory(user, TransactionType.EXPENSE);
        LocalDate date = LocalDate.of(2026, 12, 1);
        Transaction transaction = new Transaction("Supermarket", new BigDecimal("10.50"),
                TransactionType.EXPENSE, date, category, user);

        Long id = entityManager.persistAndGetId(transaction, Long.class);
        entityManager.flush();
        entityManager.clear();

        Transaction reloaded = entityManager.find(Transaction.class, id);

        assertThat(reloaded).isNotNull();
        assertThat(reloaded).isNotSameAs(transaction);
        assertThat(reloaded.getId()).isNotNull().isEqualTo(id);
        assertThat(reloaded.getDescription()).isEqualTo("Supermarket");
        // NUMERIC(12,2) comes back with scale 2: equals checks value AND scale
        assertThat(reloaded.getAmount()).isEqualTo(new BigDecimal("10.50"));
        assertThat(reloaded.getAmount().scale()).isEqualTo(2);
        assertThat(reloaded.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(reloaded.getDate()).isEqualTo(date);
        // Both parents are lazy proxies; getId() does not initialize them
        assertThat(Hibernate.isInitialized(reloaded.getUser())).isFalse();
        assertThat(Hibernate.isInitialized(reloaded.getCategory())).isFalse();
        assertThat(reloaded.getUser().getId()).isEqualTo(user.getId());
        assertThat(reloaded.getCategory().getId()).isEqualTo(category.getId());
        // Filled by the database (DEFAULT now()) and only visible after the reload (A1)
        assertThat(reloaded.getCreatedAt()).isNotNull();
    }

    @Test
    void shouldStoreTypeAsText() {
        User user = persistUser();
        Category category = persistCategory(user, TransactionType.INCOME);
        Long id = entityManager.persistAndGetId(new Transaction("Salary", new BigDecimal("3500.00"),
                TransactionType.INCOME, LocalDate.of(2026, 12, 5), category, user), Long.class);
        entityManager.flush();

        Object storedType = entityManager.getEntityManager()
                .createNativeQuery("SELECT type FROM transactions WHERE id = ?1")
                .setParameter(1, id)
                .getSingleResult();

        assertThat(storedType).isEqualTo("INCOME");
    }

    /** Behavior A1, same as User: createdAt stays null on the managed instance until reload. */
    @Test
    void createdAtIsNullBeforeReload() {
        User user = persistUser();
        Category category = persistCategory(user, TransactionType.EXPENSE);
        Transaction transaction = new Transaction("Bus", new BigDecimal("4.40"),
                TransactionType.EXPENSE, LocalDate.of(2026, 12, 2), category, user);

        entityManager.persist(transaction);
        entityManager.flush();

        assertThat(transaction.getId()).isNotNull();
        assertThat(transaction.getCreatedAt()).isNull();
    }

    /**
     * Edge case: the entity has no validation yet (Fase 4), so the last line of defense is the
     * CHECK (amount > 0) in V1. This test documents that the database rejects it.
     */
    @Test
    void databaseRejectsNonPositiveAmount() {
        User user = persistUser();
        Category category = persistCategory(user, TransactionType.EXPENSE);
        Transaction transaction = new Transaction("Invalid", new BigDecimal("-1.00"),
                TransactionType.EXPENSE, LocalDate.of(2026, 12, 3), category, user);

        assertThatThrownBy(() -> {
            entityManager.persist(transaction);
            entityManager.flush();
        }).isInstanceOf(PersistenceException.class);
    }

    private User persistUser() {
        // email has a UNIQUE constraint and the test runs on the dev database: use a unique value
        User user = new User("Test User", "user-" + UUID.randomUUID() + "@test.moneypolio.local",
                "hashed-password");
        entityManager.persist(user);
        return user;
    }

    private Category persistCategory(User user, TransactionType type) {
        Category category = new Category("Test Category", type, user);
        entityManager.persist(category);
        return category;
    }
}
