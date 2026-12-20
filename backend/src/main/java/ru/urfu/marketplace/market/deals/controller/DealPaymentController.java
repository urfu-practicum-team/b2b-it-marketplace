package ru.urfu.marketplace.market.deals.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.common.error.FieldError;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.deals.dto.DepositResponse;
import ru.urfu.marketplace.market.deals.dto.PayoutAccountInput;
import ru.urfu.marketplace.market.deals.service.DealPayments;
import ru.urfu.marketplace.market.deals.service.DealRejected;
import ru.urfu.marketplace.payments.ledger.dto.PaymentView;
import ru.urfu.marketplace.payments.provider.service.PaymentProviderFailure;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/deals/{dealId}")
public class DealPaymentController {
    private final DealPayments payments;

    public DealPaymentController(DealPayments payments) { this.payments = payments; }

    @GetMapping("/payments")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR', 'ADMIN')")
    public List<PaymentView> list(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return payments.list(user, dealId);
    }

    @PostMapping("/payments/deposit")
    @PreAuthorize("hasRole('CUSTOMER')")
    public DepositResponse deposit(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return payments.deposit(user.id(), dealId);
    }

    @PostMapping("/payments/sync")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR', 'ADMIN')")
    public List<PaymentView> sync(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return payments.sync(user, dealId);
    }

    @PostMapping("/accept")
    @PreAuthorize("hasRole('CUSTOMER')")
    public DealResponse accept(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return payments.accept(user.id(), dealId);
    }

    @PutMapping("/payout-account")
    @PreAuthorize("hasRole('EXECUTOR')")
    public DealResponse payoutAccount(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId,
                                      @Valid @RequestBody PayoutAccountInput input) {
        return payments.changePayoutAccount(user.id(), dealId, input.account());
    }

    @PostMapping("/payout")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR')")
    public DealResponse payout(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return payments.retryPayout(user, dealId);
    }

    @PostMapping("/cancel")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR')")
    public DealResponse cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return payments.cancel(user, dealId);
    }

    @PostMapping("/cancel/withdraw")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR')")
    public DealResponse withdrawCancel(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return payments.withdrawCancel(user, dealId);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidFields(MethodArgumentNotValidException error) {
        var fields = error.getBindingResult().getFieldErrors().stream()
                .map(field -> new FieldError(field.getField(), field.getDefaultMessage())).toList();
        return new ApiError("VALIDATION_ERROR", "Проверьте данные запроса.", Instant.now(), fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidRequest() {
        return new ApiError("VALIDATION_ERROR", "Проверьте данные запроса.", Instant.now(), List.of());
    }

    @ExceptionHandler(DealRejected.class)
    ResponseEntity<ApiError> rejected(DealRejected error) {
        return ResponseEntity.status(error.status()).body(new ApiError(error.code(), error.getMessage(), Instant.now(), List.of()));
    }

    @ExceptionHandler(PaymentProviderFailure.class)
    @ResponseStatus(HttpStatus.BAD_GATEWAY)
    ApiError providerUnavailable() {
        return new ApiError("PAYMENT_PROVIDER_UNAVAILABLE", "Платёжная система не ответила. Повторите попытку позже.",
                Instant.now(), List.of());
    }
}
