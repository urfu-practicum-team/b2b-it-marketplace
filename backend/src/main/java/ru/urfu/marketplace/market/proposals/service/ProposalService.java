package ru.urfu.marketplace.market.proposals.service;

import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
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

    public ProposalService(ProposalRepository proposals, OrderRepository orders, ProfileService profiles) {
        this.proposals = proposals;
        this.orders = orders;
        this.profiles = profiles;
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

    private void validateStatus(String status) {
        if (status != null && !Set.of("PENDING", "ACCEPTED", "REJECTED", "WITHDRAWN").contains(status)) {
            throw new ProposalRejected(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Неизвестный статус отклика.");
        }
    }
}
