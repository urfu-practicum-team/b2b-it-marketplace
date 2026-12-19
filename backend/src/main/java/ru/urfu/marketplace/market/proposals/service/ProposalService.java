package ru.urfu.marketplace.market.proposals.service;

import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.deals.service.DealService;
import ru.urfu.marketplace.market.orders.repository.OrderRepository;
import ru.urfu.marketplace.market.proposals.dto.ProposalInput;
import ru.urfu.marketplace.market.proposals.dto.ProposalResponse;
import ru.urfu.marketplace.market.proposals.dto.ProposalPage;
import ru.urfu.marketplace.market.proposals.entity.Proposal;
import ru.urfu.marketplace.market.proposals.repository.ProposalRepository;
import ru.urfu.marketplace.users.identity.entity.UserRole;
import ru.urfu.marketplace.users.identity.service.CurrentUser;
import ru.urfu.marketplace.users.profiles.service.ProfileService;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.UUID;

@Service
public class ProposalService {
    private final ProposalRepository proposals;
    private final OrderRepository orders;
    private final ProfileService profiles;
    private final DealService deals;

    public ProposalService(ProposalRepository proposals, OrderRepository orders, ProfileService profiles, DealService deals) {
        this.proposals = proposals;
        this.orders = orders;
        this.profiles = profiles;
        this.deals = deals;
    }

    @Transactional
    public ProposalResponse submit(UUID executorId, UUID orderId, ProposalInput input) {
        var order = orders.lockOrder(orderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var executor = profiles.executorSummaries(List.of(executorId)).get(executorId);
        if (executor == null || !"VERIFIED".equals(executor.verificationStatus())) {
            throw new ProposalRejected(HttpStatus.FORBIDDEN, "VERIFICATION_REQUIRED", "Для отклика нужна верификация.");
        }
        if (!order.isPublished()) {
            throw new ProposalRejected(HttpStatus.CONFLICT, "ORDER_CLOSED", "Приём откликов завершён.");
        }
        if (proposals.existsByOrderIdAndExecutorIdAndStatus(orderId, executorId, "PENDING")) {
            throw new ProposalRejected(HttpStatus.CONFLICT, "PROPOSAL_EXISTS", "Вы уже отправили отклик.");
        }
        return proposals.save(new Proposal(order, executorId, input)).response(executor);
    }

    @Transactional(readOnly = true)
    public String availability(UUID executorId, UUID orderId) {
        if (proposals.existsByOrderIdAndExecutorIdAndStatus(orderId, executorId, "PENDING")) {
            return "PROPOSAL_EXISTS";
        }
        return profiles.isVerified(executorId) ? "AVAILABLE" : "VERIFICATION_REQUIRED";
    }

    @Transactional(readOnly = true)
    public List<ProposalResponse> list(CurrentUser viewer, UUID orderId, String status) {
        var order = orders.findById(orderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (viewer.role() != UserRole.ADMIN && !viewer.id().equals(order.getCustomerId())) {
            throw new ProposalRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Отклики доступны только владельцу задания и администратору.");
        }
        validateStatus(status);
        var records = proposals.forOrder(orderId, status);
        var executors = profiles.executorSummaries(records.stream().map(Proposal::getExecutorId).distinct().toList());
        return records.stream().map(p -> p.response(executors.get(p.getExecutorId()))).toList();
    }

    @Transactional(readOnly = true)
    public Map<UUID, Long> counts(List<UUID> orderIds) {
        return proposals.counts(orderIds).stream().collect(Collectors.toMap(
                ProposalRepository.OrderCount::getOrderId, ProposalRepository.OrderCount::getTotal));
    }

    @Transactional(readOnly = true)
    public ProposalPage mine(UUID executorId, String status, int page, int size) {
        validateStatus(status);
        var result = proposals.findMine(executorId, status, PageRequest.of(page, size));
        var executor = profiles.executorSummaries(List.of(executorId)).get(executorId);
        var items = result.stream().map(p -> p.myResponse(executor)).toList();
        return new ProposalPage(page, size, result.getTotalElements(), result.getTotalPages(), items);
    }

    /** Выбор отклика: отклик принят, остальные отклонены, задание в работе, создана сделка. */
    @Transactional
    public DealResponse accept(UUID customerId, UUID proposalId) {
        var proposal = lockOrderAndLoad(proposalId);
        var order = proposal.getOrder();
        requireOwner(customerId, order.getCustomerId());
        requirePending(proposal);
        if (!order.isPublished()) {
            throw new ProposalRejected(HttpStatus.CONFLICT, "ORDER_CLOSED", "Приём откликов завершён.");
        }
        proposal.accept();
        for (var other : proposals.forOrder(order.getId(), "PENDING")) {
            if (!other.getId().equals(proposal.getId())) {
                other.reject();
            }
        }
        order.start();
        return deals.create(order, proposal);
    }

    @Transactional
    public ProposalResponse reject(UUID customerId, UUID proposalId) {
        var proposal = lockOrderAndLoad(proposalId);
        requireOwner(customerId, proposal.getOrder().getCustomerId());
        requirePending(proposal);
        proposal.reject();
        return view(proposal);
    }

    @Transactional
    public ProposalResponse withdraw(UUID executorId, UUID proposalId) {
        var proposal = lockOrderAndLoad(proposalId);
        if (!executorId.equals(proposal.getExecutorId())) {
            throw new ProposalRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Отозвать можно только свой отклик.");
        }
        requirePending(proposal);
        proposal.withdraw();
        return view(proposal);
    }

    /** Блокируем задание, затем читаем отклик заново, чтобы не работать с устаревшим статусом. */
    private Proposal lockOrderAndLoad(UUID proposalId) {
        var orderId = proposals.orderIdOf(proposalId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        orders.lockOrder(orderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return proposals.findById(proposalId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void requireOwner(UUID customerId, UUID ownerId) {
        if (!customerId.equals(ownerId)) {
            throw new ProposalRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Отклики обрабатывает только владелец задания.");
        }
    }

    private void requirePending(Proposal proposal) {
        if (!proposal.isPending()) {
            throw new ProposalRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Отклик уже обработан.");
        }
    }

    private ProposalResponse view(Proposal proposal) {
        var executor = profiles.executorSummaries(List.of(proposal.getExecutorId())).get(proposal.getExecutorId());
        return proposal.response(executor);
    }

    private void validateStatus(String status) {
        if (status != null && !Set.of("PENDING", "ACCEPTED", "REJECTED", "WITHDRAWN").contains(status)) {
            throw new ProposalRejected(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Неизвестный статус отклика.");
        }
    }
}
