package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.DuplicateCategoryException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.CategoryRepository;
import com.kaikypr.moneypolio.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;

    public CategoryService(CategoryRepository categoryRepository, UserRepository userRepository) {
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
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
}
