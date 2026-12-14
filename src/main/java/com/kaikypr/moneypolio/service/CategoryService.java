package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.CategoryInUseException;
import com.kaikypr.moneypolio.exception.DuplicateCategoryException;
import com.kaikypr.moneypolio.exception.ResourceNotFoundException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.CategoryRepository;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import com.kaikypr.moneypolio.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final TransactionRepository transactionRepository;

    public CategoryService(CategoryRepository categoryRepository, UserRepository userRepository,
                           TransactionRepository transactionRepository) {
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public Category create(Long userId, String name, TransactionType type) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (categoryRepository.existsByUserIdAndNameAndType(userId, name, type)) {
            throw new DuplicateCategoryException(name, type);
        }

        return categoryRepository.save(new Category(name, type, user));
    }

    @Transactional(readOnly = true)
    public List<Category> list(Long userId) {
        return categoryRepository.findByUserIdOrderByNameAscTypeAsc(userId);
    }

    @Transactional(readOnly = true)
    public Category get(Long userId, Long categoryId) {
        return findOwned(userId, categoryId);
    }

    @Transactional
    public Category rename(Long userId, Long categoryId, String newName) {
        Category category = findOwned(userId, categoryId);

        // Same name: nothing to check (the category would collide with itself)
        if (!newName.equals(category.getName())
                && categoryRepository.existsByUserIdAndNameAndType(userId, newName, category.getType())) {
            throw new DuplicateCategoryException(newName, category.getType());
        }

        // Dirty checking: the managed entity is updated on commit, no save needed
        category.setName(newName);
        return category;
    }

    @Transactional
    public void delete(Long userId, Long categoryId) {
        Category category = findOwned(userId, categoryId);

        if (transactionRepository.existsByUserIdAndCategoryId(userId, categoryId)) {
            throw new CategoryInUseException(categoryId);
        }

        try {
            categoryRepository.delete(category);
            // Forces the DELETE now, so a race with a new transaction hits ON DELETE RESTRICT here
            categoryRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new CategoryInUseException(categoryId);
        }
    }

    private Category findOwned(Long userId, Long categoryId) {
        return categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Category", categoryId));
    }
}
