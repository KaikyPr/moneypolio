package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.dto.CategoryTotalResponse;
import com.kaikypr.moneypolio.dto.DailySummaryResponse;
import com.kaikypr.moneypolio.dto.DatePeriodRequest;
import com.kaikypr.moneypolio.dto.MonthPeriodRequest;
import com.kaikypr.moneypolio.dto.MonthlyTotalResponse;
import com.kaikypr.moneypolio.service.SummaryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/summaries")
public class SummaryController {

    private final SummaryService summaryService;

    public SummaryController(SummaryService summaryService) {
        this.summaryService = summaryService;
    }

    @GetMapping("/by-category")
    public List<CategoryTotalResponse> byCategory(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                                  @Valid @ModelAttribute DatePeriodRequest request) {
        return summaryService.totalsByCategory(userId, request.toPeriod()).stream()
                .map(CategoryTotalResponse::from)
                .toList();
    }

    @GetMapping("/by-month")
    public List<MonthlyTotalResponse> byMonth(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                              @Valid @ModelAttribute MonthPeriodRequest request) {
        return summaryService.totalsByMonth(userId, request.toPeriod()).stream()
                .map(MonthlyTotalResponse::from)
                .toList();
    }

    @GetMapping("/by-day")
    public List<DailySummaryResponse> byDay(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                            @Valid @ModelAttribute DatePeriodRequest request) {
        return summaryService.totalsByDay(userId, request.toPeriod()).stream()
                .map(DailySummaryResponse::from)
                .toList();
    }
}
