package ru.urfu.marketplace.market.orders.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.common.error.FieldError;
import ru.urfu.marketplace.market.orders.dto.OrderInput;
import ru.urfu.marketplace.market.orders.dto.OrderPage;
import ru.urfu.marketplace.market.orders.service.InvalidOrderField;
import ru.urfu.marketplace.market.orders.dto.OrderResponse;
import ru.urfu.marketplace.market.orders.dto.PublishedOrderDetails;
import ru.urfu.marketplace.market.proposals.service.ProposalService;
import ru.urfu.marketplace.users.identity.entity.UserRole;
import ru.urfu.marketplace.market.orders.service.OrderService;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {
    private final OrderService orders;
    private final ProposalService proposals;

    public OrderController(OrderService orders, ProposalService proposals) {
        this.orders = orders;
        this.proposals = proposals;
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse publish(@AuthenticationPrincipal CurrentUser user,
                                 @Valid @RequestBody OrderInput input) {
        return orders.publish(user.id(), input);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidFields(MethodArgumentNotValidException error) {
        var details = error.getBindingResult().getFieldErrors().stream()
                .map(field -> new FieldError(field.getField(), field.getDefaultMessage())).toList();
        return new ApiError("VALIDATION_ERROR", "Проверьте поля задания.", Instant.now(), details);
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public OrderPage published(@AuthenticationPrincipal CurrentUser user,
                               @RequestParam(required = false) String q, @RequestParam(required = false) String category,
                               @RequestParam(required = false) Set<Short> skillIds,
                               @RequestParam(required = false) BigDecimal budgetFrom, @RequestParam(required = false) BigDecimal budgetTo,
                               @RequestParam(defaultValue = "publishedAt,desc") String sort,
                               @RequestParam(defaultValue = "0") @Min(0) int page,
                               @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return orders.published(user.id(), q, category, skillIds, budgetFrom, budgetTo, sort, page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public PublishedOrderDetails published(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        var order = orders.published(user.id(), id);
        var availability = user.role() == UserRole.EXECUTOR ? proposals.availability(user.id(), id) : null;
        return new PublishedOrderDetails(order, availability);
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderPage mine(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) String status,
                          @RequestParam(required = false) UUID focusId,
                          @RequestParam(defaultValue = "0") @Min(0) int page,
                          @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return orders.mine(user.id(), status, page, size, focusId);
    }

    @GetMapping("/my/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderResponse mine(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return orders.mine(user.id(), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderResponse edit(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                              @Valid @RequestBody OrderInput input) {
        return orders.edit(user.id(), id, input);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderResponse cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return orders.cancel(user.id(), id);
    }

    @ExceptionHandler(InvalidOrderField.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidField(InvalidOrderField error) {
        return new ApiError("VALIDATION_ERROR", "Проверьте поля задания.", Instant.now(),
                List.of(new FieldError(error.field(), error.getMessage())));
    }
}
