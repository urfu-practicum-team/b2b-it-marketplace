package ru.urfu.marketplace.market.deals.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.common.error.FieldError;
import ru.urfu.marketplace.market.deals.dto.CommissionInput;
import ru.urfu.marketplace.market.deals.dto.CommissionPreview;
import ru.urfu.marketplace.market.deals.dto.CommissionSetting;
import ru.urfu.marketplace.market.deals.service.CommissionRejected;
import ru.urfu.marketplace.market.deals.service.CommissionService;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class CommissionController {
    private final CommissionService commission;

    public CommissionController(CommissionService commission) { this.commission = commission; }

    @GetMapping("/commission/current")
    public CommissionSetting current() {
        return commission.current();
    }

    @GetMapping("/commission/preview")
    public CommissionPreview preview(@RequestParam BigDecimal amount) {
        return commission.preview(amount);
    }

    @PutMapping("/admin/commission")
    @PreAuthorize("hasRole('ADMIN')")
    public CommissionSetting update(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CommissionInput input) {
        return commission.update(user.id(), input.ratePercent());
    }

    @ExceptionHandler(CommissionRejected.class)
    ResponseEntity<ApiError> rejected(CommissionRejected error) {
        return ResponseEntity.status(error.status()).body(new ApiError(error.code(), error.getMessage(), Instant.now(), List.of()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidFields(MethodArgumentNotValidException error) {
        var fields = error.getBindingResult().getFieldErrors().stream()
                .map(field -> new FieldError(field.getField(), field.getDefaultMessage())).toList();
        return new ApiError("VALIDATION_ERROR", "Проверьте ставку комиссии.", Instant.now(), fields);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidAmount() {
        return new ApiError("VALIDATION_ERROR", "Укажите сумму числом.", Instant.now(), List.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidRequest() {
        return new ApiError("VALIDATION_ERROR", "Проверьте данные запроса.", Instant.now(), List.of());
    }
}
