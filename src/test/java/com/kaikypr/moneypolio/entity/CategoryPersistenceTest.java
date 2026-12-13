package com.kaikypr.moneypolio.entity;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Persistence test for the Category entity against the real PostgreSQL database.
 *
 * Same setup as UserPersistenceTest: Replace.NONE keeps PostgreSQL, Flyway applies V1 and
 * Hibernate (ddl-auto=validate) checks the mapping. Every test is rolled back at the end.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
class CategoryPersistenceTest {

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void shouldPersistAndReloadCategory() {
        User user = persistUser();
        Category category = new Category("Salary", TransactionType.INCOME, user);

        Long id = entityManager.persistAndGetId(category, Long.class);
        entityManager.flush();
        entityManager.clear();

        Category reloaded = entityManager.find(Category.class, id);

        assertThat(reloaded).isNotNull();
        assertThat(reloaded).isNotSameAs(category);
        assertThat(reloaded.getId()).isNotNull().isEqualTo(id);
        assertThat(reloaded.getName()).isEqualTo("Salary");
        assertThat(reloaded.getType()).isEqualTo(TransactionType.INCOME);
        // The owner is loaded lazily: getId() on the proxy does not hit the database
        assertThat(Hibernate.isInitialized(reloaded.getUser())).isFalse();
        assertThat(reloaded.getUser().getId()).isEqualTo(user.getId());
    }

    /**
     * Proves EnumType.STRING: the column holds the enum name, which is what the
     * CHECK constraint (type IN ('INCOME', 'EXPENSE')) expects. ORDINAL would store 0/1.
     */
    @Test
    void shouldStoreTypeAsText() {
        User user = persistUser();
        Long id = entityManager.persistAndGetId(
                new Category("Groceries", TransactionType.EXPENSE, user), Long.class);
        entityManager.flush();

        Object storedType = entityManager.getEntityManager()
                .createNativeQuery("SELECT type FROM categories WHERE id = ?1")
                .setParameter(1, id)
                .getSingleResult();

        assertThat(storedType).isEqualTo("EXPENSE");
    }

    private User persistUser() {
        // email has a UNIQUE constraint and the test runs on the dev database: use a unique value
        User user = new User("Test User", "user-" + UUID.randomUUID() + "@test.moneypolio.local",
                "hashed-password");
        entityManager.persist(user);
        return user;
    }
}
