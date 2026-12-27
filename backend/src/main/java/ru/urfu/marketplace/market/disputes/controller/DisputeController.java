package ru.urfu.marketplace.market.disputes.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.common.error.FieldError;
import ru.urfu.marketplace.market.disputes.dto.DisputeInput;
import ru.urfu.marketplace.market.disputes.dto.DisputePage;
import ru.urfu.marketplace.market.disputes.dto.DisputeResolutionInput;
import ru.urfu.marketplace.market.disputes.dto.DisputeResponse;
import ru.urfu.marketplace.market.disputes.service.DisputeRejected;
import ru.urfu.marketplace.market.disputes.service.DisputeService;
import ru.urfu.marketplace.payments.provider.service.PaymentProviderFailure;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DisputeController {
    private final DisputeService disputes;

    public DisputeController(DisputeService disputes) {
        this.disputes = disputes;
    }

    @PostMapping("/deals/{dealId}/disputes")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public DisputeResponse open(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId,
                                @Valid @RequestBody DisputeInput input) {
        return disputes.open(user.id(), dealId, input);
    }

    @GetMapping("/admin/disputes")
    public DisputePage queue(@RequestParam(defaultValue = "OPEN") String status,
                             @RequestParam(defaultValue = "0") @Min(0) int page,
                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return disputes.queue(status, page, size);
    }

    @PostMapping("/admin/disputes/{disputeId}/resolve")
    public DisputeResponse resolve(@AuthenticationPrincipal CurrentUser admin, @PathVariable UUID disputeId,
                                   @Valid @RequestBody DisputeResolutionInput input) {
        return disputes.resolve(admin.id(), disputeId, input);
    }

    @PostMapping("/admin/disputes/{disputeId}/retry")
    public DisputeResponse retry(@PathVariable UUID disputeId) {
        return disputes.retry(disputeId);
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

    @ExceptionHandler(DisputeRejected.class)
    ResponseEntity<ApiError> rejected(DisputeRejected error) {
        return ResponseEntity.status(error.status()).body(new ApiError(error.code(), error.getMessage(), Instant.now(), List.of()));
    }

    @ExceptionHandler(PaymentProviderFailure.class)
    @ResponseStatus(HttpStatus.BAD_GATEWAY)
    ApiError providerUnavailable() {
        return new ApiError("PAYMENT_PROVIDER_UNAVAILABLE", "Платёжная система не ответила. Повторите попытку позже.",
                Instant.now(), List.of());
    }
}
