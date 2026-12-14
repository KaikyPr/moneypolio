package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.dto.CategoryCreateRequest;
import com.kaikypr.moneypolio.dto.CategoryRenameRequest;
import com.kaikypr.moneypolio.dto.CategoryResponse;
import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.service.CategoryService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @PostMapping
    public ResponseEntity<CategoryResponse> create(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                                   @Valid @RequestBody CategoryCreateRequest request) {
        Category category = categoryService.create(userId, request.name(), request.type());

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(category.getId())
                .toUri();

        return ResponseEntity.created(location).body(CategoryResponse.from(category));
    }

    @GetMapping
    public List<CategoryResponse> list(@RequestHeader(ApiHeaders.USER_ID) Long userId) {
        return categoryService.list(userId).stream()
                .map(CategoryResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public CategoryResponse get(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                @PathVariable Long id) {
        return CategoryResponse.from(categoryService.get(userId, id));
    }

    @PatchMapping("/{id}")
    public CategoryResponse rename(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                   @PathVariable Long id,
                                   @Valid @RequestBody CategoryRenameRequest request) {
        return CategoryResponse.from(categoryService.rename(userId, id, request.name()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                       @PathVariable Long id) {
        categoryService.delete(userId, id);
        return ResponseEntity.noContent().build();
    }
}