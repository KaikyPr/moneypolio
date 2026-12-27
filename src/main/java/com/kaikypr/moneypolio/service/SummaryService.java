package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.repository.CategoryTotal;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SummaryService {

    private final TransactionRepository transactionRepository;

    public SummaryService(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryTotal> totalsByCategory(Long userId, DatePeriod period) {
        return transactionRepository.sumByCategoryByUserId(userId, period.startDate(), period.endDate());
    }
}
