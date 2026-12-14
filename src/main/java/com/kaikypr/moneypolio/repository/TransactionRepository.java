package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.Transaction;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface TransactionRepository extends Repository<Transaction, Long> {

    Transaction save(Transaction transaction);

    void delete(Transaction transaction);

    Optional<Transaction> findByIdAndUserId(Long id, Long userId);

    List<Transaction> findByUserIdOrderByDateDescIdDesc(Long userId);

    boolean existsByUserIdAndCategoryId(Long userId, Long categoryId);

    @Query("""
            SELECT COALESCE(SUM(
                CASE WHEN t.type = com.kaikypr.moneypolio.entity.TransactionType.INCOME
                     THEN t.amount
                     ELSE -t.amount
                END), 0)
            FROM Transaction t
            WHERE t.user.id = :userId
            """)
    BigDecimal calculateBalanceByUserId(@Param("userId") Long userId);
}
