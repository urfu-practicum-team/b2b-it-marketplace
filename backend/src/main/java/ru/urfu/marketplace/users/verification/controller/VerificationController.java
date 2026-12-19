package ru.urfu.marketplace.users.verification.controller;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.users.identity.service.CurrentUser;
import ru.urfu.marketplace.users.verification.dto.VerificationDecisionInput;
import ru.urfu.marketplace.users.verification.dto.VerificationPage;
import ru.urfu.marketplace.users.verification.dto.VerificationRequestInput;
import ru.urfu.marketplace.users.verification.dto.VerificationResponse;
import ru.urfu.marketplace.users.verification.entity.RequestStatus;
import ru.urfu.marketplace.users.verification.service.VerificationException;
import ru.urfu.marketplace.users.verification.service.VerificationService;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class VerificationController {
    private final VerificationService service;

    public VerificationController(VerificationService service) {
        this.service = service;
    }

    @PostMapping("/verification-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public VerificationResponse submit(@AuthenticationPrincipal CurrentUser user,
                                       @RequestBody VerificationRequestInput input) {
        return service.submit(user.id(), input);
    }

    @GetMapping("/verification-requests/me")
    public List<VerificationResponse> history(@AuthenticationPrincipal CurrentUser user) {
        return service.history(user.id());
    }

    @GetMapping("/admin/verification-requests")
    public VerificationPage queue(@RequestParam(required = false) RequestStatus status,
                                  @RequestParam(defaultValue = "0") @Min(0) int page,
                                  @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.queue(status, page, size);
    }

    @GetMapping("/admin/verification-requests/{requestId}")
    public VerificationResponse detail(@PathVariable UUID requestId) {
        return service.detail(requestId);
    }

    @PostMapping("/admin/verification-requests/{requestId}/approve")
    public VerificationResponse approve(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID requestId,
                                        @RequestBody VerificationDecisionInput input) {
        return service.decide(user.id(), requestId, true, input);
    }

    @PostMapping("/admin/verification-requests/{requestId}/reject")
    public VerificationResponse reject(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID requestId,
                                       @RequestBody VerificationDecisionInput input) {
        return service.decide(user.id(), requestId, false, input);
    }

    @ExceptionHandler(VerificationException.class)
    ResponseEntity<ApiError> rejected(VerificationException error) {
        return ResponseEntity.status(error.status())
                .body(new ApiError(error.code(), error.getMessage(), Instant.now(), List.of()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HandlerMethodValidationException.class,
            MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidRequest() {
        return new ApiError("VALIDATION_ERROR", "Проверьте параметры запроса.", Instant.now(), List.of());
    }
}
