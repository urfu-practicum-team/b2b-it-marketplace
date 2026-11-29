package ru.urfu.marketplace.users.profiles.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import ru.urfu.marketplace.users.identity.service.CurrentUser;
import ru.urfu.marketplace.users.profiles.dto.PortfolioItemInput;
import ru.urfu.marketplace.users.profiles.dto.PortfolioItemResponse;
import ru.urfu.marketplace.users.profiles.service.PortfolioService;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/executors")
public class PortfolioController {
    private final PortfolioService portfolio;

    public PortfolioController(PortfolioService portfolio) { this.portfolio = portfolio; }

    @GetMapping("/{executorId}/portfolio")
    public List<PortfolioItemResponse> list(@PathVariable UUID executorId) { return portfolio.publicList(executorId); }

    @PostMapping("/me/portfolio")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('EXECUTOR')")
    public PortfolioItemResponse create(@AuthenticationPrincipal CurrentUser user,
                                        @Valid @RequestBody PortfolioItemInput input) {
        return portfolio.create(user.id(), input);
    }

    @PutMapping("/me/portfolio/{itemId}")
    @PreAuthorize("hasRole('EXECUTOR')")
    public PortfolioItemResponse edit(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID itemId,
                                      @Valid @RequestBody PortfolioItemInput input) {
        return portfolio.edit(user.id(), itemId, input);
    }
}
