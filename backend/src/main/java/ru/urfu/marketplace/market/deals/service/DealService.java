package ru.urfu.marketplace.market.deals.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.market.deals.dto.DealPage;
import ru.urfu.marketplace.market.deals.dto.DealParty;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.deals.entity.Deal;
import ru.urfu.marketplace.market.deals.repository.DealRepository;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.orders.repository.OrderRepository;
import ru.urfu.marketplace.market.proposals.entity.Proposal;
import ru.urfu.marketplace.users.identity.entity.UserRole;
import ru.urfu.marketplace.users.identity.service.CurrentUser;
import ru.urfu.marketplace.users.profiles.service.ProfileService;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DealService {
    private static final Set<String> STATUSES = Set.of("PENDING_FUNDING", "IN_PROGRESS", "IN_REVIEW", "ACCEPTED",
            "COMPLETED", "DISPUTED", "CANCELLED", "REFUNDED");

    private final DealRepository deals;
    private final OrderRepository orders;
    private final ProfileService profiles;
    private final CommissionService commission;

    public DealService(DealRepository deals, OrderRepository orders, ProfileService profiles, CommissionService commission) {
        this.deals = deals;
        this.orders = orders;
        this.profiles = profiles;
        this.commission = commission;
    }

    /** Вызывается из транзакции принятия отклика: ставка комиссии фиксируется в сделке. */
    @Transactional
    public DealResponse create(MarketOrder order, Proposal proposal) {
        var deal = deals.save(new Deal(order, proposal, commission.currentRate()));
        return respond(List.of(deal)).get(0);
    }

    @Transactional(readOnly = true)
    public DealPage mine(UUID userId, String status, int page, int size) {
        if (status != null && !STATUSES.contains(status)) {
            throw new DealRejected(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Неизвестный статус сделки.");
        }
        var result = deals.findMine(userId, status, PageRequest.of(page, size));
        return new DealPage(page, size, result.getTotalElements(), result.getTotalPages(), respond(result.getContent()));
    }

    @Transactional(readOnly = true)
    public DealResponse get(CurrentUser viewer, UUID id) {
        var deal = deals.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!isParticipant(viewer, deal)) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Сделка доступна только её участникам и администратору.");
        }
        return respond(List.of(deal)).get(0);
    }

    private boolean isParticipant(CurrentUser viewer, Deal deal) {
        return viewer.role() == UserRole.ADMIN || viewer.id().equals(deal.getCustomerId())
                || viewer.id().equals(deal.getExecutorId());
    }

    private List<DealResponse> respond(List<Deal> list) {
        var byOrder = orders.findAllById(list.stream().map(Deal::getOrderId).distinct().toList()).stream()
                .collect(Collectors.toMap(MarketOrder::getId, Function.identity()));
        var customers = profiles.customerSummaries(list.stream().map(Deal::getCustomerId).distinct().toList());
        var executors = profiles.executorSummaries(list.stream().map(Deal::getExecutorId).distinct().toList());
        return list.stream().map(deal -> {
            var order = byOrder.get(deal.getOrderId());
            var customer = customers.get(deal.getCustomerId());
            var executor = executors.get(deal.getExecutorId());
            return deal.response(order.getTitle(), order.isNdaRequired(),
                    new DealParty(deal.getCustomerId(), customer == null ? null : customer.fullName()),
                    new DealParty(deal.getExecutorId(), executor == null ? null : executor.displayName()));
        }).toList();
    }
}
