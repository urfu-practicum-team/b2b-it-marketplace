package ru.urfu.marketplace.market.reviews.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.common.error.FieldError;
import ru.urfu.marketplace.market.deals.service.DealRejected;
import ru.urfu.marketplace.market.reviews.dto.ReviewInput;
import ru.urfu.marketplace.market.reviews.dto.ReviewPage;
import ru.urfu.marketplace.market.reviews.dto.ReviewResponse;
import ru.urfu.marketplace.market.reviews.service.ReviewRejected;
import ru.urfu.marketplace.market.reviews.service.ReviewService;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ReviewController {
    private final ReviewService reviews;

    public ReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @PostMapping("/deals/{dealId}/reviews")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse create(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId,
                                 @Valid @RequestBody ReviewInput input) {
        return reviews.create(user.id(), dealId, input);
    }

    @GetMapping("/deals/{dealId}/reviews")
    public List<ReviewResponse> forDeal(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return reviews.forDeal(user, dealId);
    }

    @GetMapping("/users/{userId}/reviews")
    public ReviewPage forExecutor(@PathVariable UUID userId, @RequestParam(defaultValue = "0") @Min(0) int page,
                                  @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return reviews.forExecutor(userId, page, size);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidFields(MethodArgumentNotValidException error) {
        var fields = error.getBindingResult().getFieldErrors().stream()
                .map(field -> new FieldError(field.getField(), field.getDefaultMessage())).toList();
        return new ApiError("VALIDATION_ERROR", "Проверьте оценку и текст отзыва.", Instant.now(), fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidRequest() {
        return new ApiError("VALIDATION_ERROR", "Проверьте оценку и текст отзыва.", Instant.now(), List.of());
    }

    @ExceptionHandler(ReviewRejected.class)
    ResponseEntity<ApiError> rejected(ReviewRejected error) {
        return ResponseEntity.status(error.status()).body(new ApiError(error.code(), error.getMessage(), Instant.now(), List.of()));
    }

    @ExceptionHandler(DealRejected.class)
    ResponseEntity<ApiError> dealUnavailable(DealRejected error) {
        return ResponseEntity.status(error.status()).body(new ApiError(error.code(), error.getMessage(), Instant.now(), List.of()));
    }
}
