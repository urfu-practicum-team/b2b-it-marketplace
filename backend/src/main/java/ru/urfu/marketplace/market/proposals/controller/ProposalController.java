package ru.urfu.marketplace.market.proposals.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.common.error.FieldError;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.proposals.dto.ProposalInput;
import ru.urfu.marketplace.market.proposals.dto.ProposalResponse;
import ru.urfu.marketplace.market.proposals.dto.ProposalPage;
import ru.urfu.marketplace.market.proposals.service.ProposalRejected;
import ru.urfu.marketplace.market.proposals.service.ProposalService;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ProposalController {
    private final ProposalService proposals;

    public ProposalController(ProposalService proposals) { this.proposals = proposals; }

    @PostMapping("/orders/{orderId}/proposals")
    @PreAuthorize("hasRole('EXECUTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public ProposalResponse submit(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID orderId,
                                   @Valid @RequestBody ProposalInput input) {
        return proposals.submit(user.id(), orderId, input);
    }

    @GetMapping("/orders/{orderId}/proposals")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN')")
    public List<ProposalResponse> list(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID orderId,
                                       @RequestParam(required = false) String status) {
        return proposals.list(user, orderId, status);
    }

    @GetMapping("/proposals/my")
    @PreAuthorize("hasRole('EXECUTOR')")
    public ProposalPage mine(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) String status,
                             @RequestParam(defaultValue = "0") @Min(0) int page,
                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return proposals.mine(user.id(), status, page, size);
    }

    @PostMapping("/proposals/{proposalId}/accept")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.CREATED)
    public DealResponse accept(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID proposalId) {
        return proposals.accept(user.id(), proposalId);
    }

    @PostMapping("/proposals/{proposalId}/reject")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ProposalResponse reject(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID proposalId) {
        return proposals.reject(user.id(), proposalId);
    }

    @PostMapping("/proposals/{proposalId}/withdraw")
    @PreAuthorize("hasRole('EXECUTOR')")
    public ProposalResponse withdraw(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID proposalId) {
        return proposals.withdraw(user.id(), proposalId);
    }

    @ExceptionHandler(ProposalRejected.class)
    ResponseEntity<ApiError> rejected(ProposalRejected error) {
        return ResponseEntity.status(error.status()).body(new ApiError(error.code(), error.getMessage(), Instant.now(), List.of()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidFields(MethodArgumentNotValidException error) {
        var fields = error.getBindingResult().getFieldErrors().stream()
                .map(field -> new FieldError(field.getField(), field.getDefaultMessage())).toList();
        return new ApiError("VALIDATION_ERROR", "Проверьте поля отклика.", Instant.now(), fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidRequest() {
        return new ApiError("VALIDATION_ERROR", "Проверьте данные отклика.", Instant.now(), List.of());
    }
}
