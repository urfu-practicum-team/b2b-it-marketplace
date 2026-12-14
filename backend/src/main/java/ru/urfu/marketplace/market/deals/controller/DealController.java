package ru.urfu.marketplace.market.deals.controller;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.market.deals.dto.DealPage;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.deals.service.DealRejected;
import ru.urfu.marketplace.market.deals.service.DealService;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DealController {
    private final DealService deals;

    public DealController(DealService deals) { this.deals = deals; }

    @GetMapping("/deals")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR')")
    public DealPage mine(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) String status,
                         @RequestParam(defaultValue = "0") @Min(0) int page,
                         @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return deals.mine(user.id(), status, page, size);
    }

    @GetMapping("/deals/{dealId}")
    public DealResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return deals.get(user, dealId);
    }

    @ExceptionHandler(DealRejected.class)
    ResponseEntity<ApiError> rejected(DealRejected error) {
        return ResponseEntity.status(error.status()).body(new ApiError(error.code(), error.getMessage(), Instant.now(), List.of()));
    }
}
