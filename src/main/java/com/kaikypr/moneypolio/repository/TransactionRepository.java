package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TransactionRepository extends Repository<Transaction, Long> {

    Transaction save(Transaction transaction);

    void delete(Transaction transaction);

    Optional<Transaction> findByIdAndUserId(Long id, Long userId);

    // A null filter means "do not filter by this". The userId is always required and never optional.
    // Both dates are inclusive. The ordering comes only from the Sort parameter.
    // The CAST exists because PostgreSQL cannot infer the type of a date parameter used only in "IS NULL".
    @Query("""
            SELECT t
            FROM Transaction t
            WHERE t.user.id = :userId
              AND (CAST(:startDate AS LocalDate) IS NULL OR t.date >= :startDate)
              AND (CAST(:endDate AS LocalDate) IS NULL OR t.date <= :endDate)
              AND (:categoryId IS NULL OR t.category.id = :categoryId)
              AND (:type IS NULL OR t.type = :type)
            """)
    List<Transaction> findFilteredByUserId(@Param("userId") Long userId,
                                           @Param("startDate") LocalDate startDate,
                                           @Param("endDate") LocalDate endDate,
                                           @Param("categoryId") Long categoryId,
                                           @Param("type") TransactionType type,
                                           Sort sort,
                                           Limit limit);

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

    // Both dates are required and inclusive, so no CAST is needed here.
    // The inner join leaves out categories without transactions in the period.
    // ORDER BY repeats the sum; the category id is the tie-breaker that keeps the order deterministic.
    @Query("""
            SELECT new com.kaikypr.moneypolio.repository.CategoryTotal(
                c.id, c.name, c.type, COALESCE(SUM(t.amount), 0))
            FROM Transaction t
            JOIN t.category c
            WHERE t.user.id = :userId
              AND t.date BETWEEN :startDate AND :endDate
            GROUP BY c.id, c.name, c.type
            ORDER BY c.type ASC, COALESCE(SUM(t.amount), 0) DESC, c.id ASC
            """)
    List<CategoryTotal> sumByCategoryByUserId(@Param("userId") Long userId,
                                              @Param("startDate") LocalDate startDate,
                                              @Param("endDate") LocalDate endDate);

    // Both dates are required and inclusive. The period is filtered by t.date, never by YEAR() or MONTH(),
    // so the (user_id, date) index can be used.
    // Year and month are both grouped: MONTH alone would mix December 2025 with December 2026.
    // Each CASE keeps one type and counts the other as 0, so both sums come in the same row.
    // Months without transactions have no row here: SummaryService fills them in.
    @Query("""
            SELECT new com.kaikypr.moneypolio.repository.MonthlyTotal(
                YEAR(t.date),
                MONTH(t.date),
                COALESCE(SUM(
                    CASE WHEN t.type = com.kaikypr.moneypolio.entity.TransactionType.INCOME
                         THEN t.amount
                         ELSE 0
                    END), 0),
                COALESCE(SUM(
                    CASE WHEN t.type = com.kaikypr.moneypolio.entity.TransactionType.EXPENSE
                         THEN t.amount
                         ELSE 0
                    END), 0))
            FROM Transaction t
            WHERE t.user.id = :userId
              AND t.date BETWEEN :startDate AND :endDate
            GROUP BY YEAR(t.date), MONTH(t.date)
            ORDER BY YEAR(t.date) ASC, MONTH(t.date) ASC
            """)
    List<MonthlyTotal> sumByMonthByUserId(@Param("userId") Long userId,
                                          @Param("startDate") LocalDate startDate,
                                          @Param("endDate") LocalDate endDate);

    // Both dates are required and inclusive.
    // Same sums as sumByMonthByUserId, grouped by the whole date.
    // Days without transactions have no row here: SummaryService fills them in.
    @Query("""
            SELECT new com.kaikypr.moneypolio.repository.DailyTotal(
                t.date,
                COALESCE(SUM(
                    CASE WHEN t.type = com.kaikypr.moneypolio.entity.TransactionType.INCOME
                         THEN t.amount
                         ELSE 0
                    END), 0),
                COALESCE(SUM(
                    CASE WHEN t.type = com.kaikypr.moneypolio.entity.TransactionType.EXPENSE
                         THEN t.amount
                         ELSE 0
                    END), 0))
            FROM Transaction t
            WHERE t.user.id = :userId
              AND t.date BETWEEN :startDate AND :endDate
            GROUP BY t.date
            ORDER BY t.date ASC
            """)
    List<DailyTotal> sumByDayByUserId(@Param("userId") Long userId,
                                      @Param("startDate") LocalDate startDate,
                                      @Param("endDate") LocalDate endDate);

    // Strictly before the date: the date itself is already in sumByDayByUserId and must not count twice.
    // The COALESCE is required: without any previous transaction, SUM returns null.
    @Query("""
            SELECT COALESCE(SUM(
                CASE WHEN t.type = com.kaikypr.moneypolio.entity.TransactionType.INCOME
                     THEN t.amount
                     ELSE -t.amount
                END), 0)
            FROM Transaction t
            WHERE t.user.id = :userId
              AND t.date < :date
            """)
    BigDecimal calculateBalanceBeforeDateByUserId(@Param("userId") Long userId, @Param("date") LocalDate date);
}
