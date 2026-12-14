package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends Repository<Category, Long> {

    Category save(Category category);

    void delete(Category category);

    void flush();

    Optional<Category> findByIdAndUserId(Long id, Long userId);

    List<Category> findByUserIdOrderByNameAscTypeAsc(Long userId);

    boolean existsByUserIdAndNameAndType(Long userId, String name, TransactionType type);
}
