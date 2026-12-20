package ru.urfu.marketplace.market.deals.controller;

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
import ru.urfu.marketplace.market.deals.dto.DealPage;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.deals.dto.NdaDecisionInput;
import ru.urfu.marketplace.market.deals.dto.NdaResponse;
import ru.urfu.marketplace.market.deals.dto.RevisionInput;
import ru.urfu.marketplace.market.deals.dto.SubmissionInput;
import ru.urfu.marketplace.market.deals.dto.SubmissionResponse;
import ru.urfu.marketplace.market.deals.service.DealRejected;
import ru.urfu.marketplace.market.deals.service.DealService;
import ru.urfu.marketplace.market.deals.service.NdaService;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DealController {
    private final DealService deals;

    private final NdaService nda;

    public DealController(DealService deals, NdaService nda) {
        this.deals = deals;
        this.nda = nda;
    }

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

    @GetMapping("/deals/{dealId}/nda")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR')")
    public NdaResponse nda(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return nda.get(user.id(), dealId);
    }

    @GetMapping(value = "/deals/{dealId}/nda/preview", produces = "text/plain;charset=UTF-8")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<String> previewNda(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        String text = nda.preview(user, dealId);
        return ResponseEntity.ok().eTag(NdaService.tag(text)).body(text);
    }

    @PostMapping("/deals/{dealId}/nda")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.CREATED)
    public NdaResponse sendNda(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId,
                               @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return nda.send(user, dealId, ifMatch);
    }

    @PostMapping("/deals/{dealId}/nda/decision")
    @PreAuthorize("hasRole('EXECUTOR')")
    public NdaResponse decideNda(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId,
                                 @Valid @RequestBody NdaDecisionInput input) {
        return nda.decide(user.id(), dealId, input.status());
    }

    @PostMapping("/deals/{dealId}/submissions")
    @PreAuthorize("hasRole('EXECUTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public SubmissionResponse submit(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId,
                                     @Valid @RequestBody SubmissionInput input) {
        return deals.submit(user.id(), dealId, input);
    }

    @GetMapping("/deals/{dealId}/submissions")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'EXECUTOR', 'ADMIN')")
    public List<SubmissionResponse> submissions(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId) {
        return deals.submissions(user, dealId);
    }

    @PostMapping("/deals/{dealId}/request-revision")
    @PreAuthorize("hasRole('CUSTOMER')")
    public DealResponse requestRevision(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID dealId,
                                        @Valid @RequestBody RevisionInput input) {
        return deals.requestRevision(user.id(), dealId, input.comment());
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
}
