package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.ResourceNotFoundException;
import com.kaikypr.moneypolio.exception.TransactionTypeMismatchException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.CategoryRepository;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import com.kaikypr.moneypolio.repository.UserRepository;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class TransactionService {

    // Both end with the id, so the order is always deterministic
    private static final Sort BY_DATE = Sort.by(Sort.Order.desc("date"), Sort.Order.desc("id"));
    private static final Sort BY_AMOUNT = Sort.by(
            Sort.Order.desc("amount"), Sort.Order.desc("date"), Sort.Order.desc("id"));

    private final TransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;

    public TransactionService(TransactionRepository transactionRepository,
                              CategoryRepository categoryRepository, UserRepository userRepository) {
        this.transactionRepository = transactionRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public Transaction create(Long userId, TransactionCommand command) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        Category category = findOwnedCategoryWithSameType(userId, command);

        return transactionRepository.save(new Transaction(command.description(), command.amount(),
                command.type(), command.date(), category, user));
    }

    @Transactional(readOnly = true)
    public List<Transaction> list(Long userId, TransactionFilter filter) {
        return transactionRepository.findFilteredByUserId(userId, filter.startDate(), filter.endDate(),
                filter.categoryId(), filter.type(), toSort(filter.sort()), toLimit(filter.limit()));
    }

    @Transactional(readOnly = true)
    public Transaction get(Long userId, Long transactionId) {
        return findOwned(userId, transactionId);
    }

    @Transactional
    public Transaction update(Long userId, Long transactionId, TransactionCommand command) {
        Transaction transaction = findOwned(userId, transactionId);
        Category category = findOwnedCategoryWithSameType(userId, command);

        // Dirty checking: the managed entity is updated on commit, no save needed
        transaction.setDescription(command.description());
        transaction.setAmount(command.amount());
        transaction.setType(command.type());
        transaction.setDate(command.date());
        transaction.setCategory(category);
        return transaction;
    }

    @Transactional
    public void delete(Long userId, Long transactionId) {
        transactionRepository.delete(findOwned(userId, transactionId));
    }

    @Transactional(readOnly = true)
    public BigDecimal getBalance(Long userId) {
        return transactionRepository.calculateBalanceByUserId(userId);
    }

    private static Sort toSort(TransactionSort sort) {
        // Resolved before the switch, because a switch on null throws NullPointerException
        TransactionSort effectiveSort = sort == null ? TransactionSort.DATE : sort;
        // No default branch: a new enum constant without a case here fails to compile
        return switch (effectiveSort) {
            case DATE -> BY_DATE;
            case AMOUNT -> BY_AMOUNT;
        };
    }

    private static Limit toLimit(Integer limit) {
        return limit == null ? Limit.unlimited() : Limit.of(limit);
    }

    private Transaction findOwned(Long userId, Long transactionId) {
        return transactionRepository.findByIdAndUserId(transactionId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction", transactionId));
    }

    // Shared by create and update: the category must belong to the user and have the same type
    private Category findOwnedCategoryWithSameType(Long userId, TransactionCommand command) {
        Long categoryId = command.categoryId();
        Category category = categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Category", categoryId));

        if (command.type() != category.getType()) {
            throw new TransactionTypeMismatchException(command.type(), categoryId, category.getType());
        }
        return category;
    }
}
