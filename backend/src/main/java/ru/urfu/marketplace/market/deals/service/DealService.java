package ru.urfu.marketplace.market.deals.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.files.access.service.FileService;
import ru.urfu.marketplace.market.deals.dto.DealPage;
import ru.urfu.marketplace.market.deals.dto.DealParty;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.deals.dto.SubmissionInput;
import ru.urfu.marketplace.market.deals.dto.SubmissionResponse;
import ru.urfu.marketplace.market.deals.entity.Deal;
import ru.urfu.marketplace.market.deals.entity.DealSubmission;
import ru.urfu.marketplace.market.deals.repository.DealRepository;
import ru.urfu.marketplace.market.deals.repository.DealSubmissionRepository;
import ru.urfu.marketplace.market.disputes.entity.Dispute;
import ru.urfu.marketplace.payments.ledger.service.PaymentService;
import ru.urfu.marketplace.market.disputes.repository.DisputeRepository;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.orders.repository.OrderRepository;
import ru.urfu.marketplace.market.proposals.entity.Proposal;
import ru.urfu.marketplace.users.identity.entity.UserRole;
import ru.urfu.marketplace.users.identity.service.CurrentUser;
import ru.urfu.marketplace.users.profiles.service.ProfileService;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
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
    private final DealSubmissionRepository submissions;
    private final FileService fileService;
    private final DisputeRepository disputes;
    private final PaymentService payments;

    public DealService(DealRepository deals, OrderRepository orders, ProfileService profiles, CommissionService commission,
                       DealSubmissionRepository submissions, FileService fileService, DisputeRepository disputes,
                       PaymentService payments) {
        this.payments = payments;
        this.disputes = disputes;
        this.submissions = submissions;
        this.fileService = fileService;
        this.deals = deals;
        this.orders = orders;
        this.profiles = profiles;
        this.commission = commission;
    }

    /** Вызывается из транзакции принятия отклика: ставка комиссии фиксируется в сделке. */
    @Transactional
    public DealResponse create(MarketOrder order, Proposal proposal) {
        var deal = deals.saveAndFlush(new Deal(order, proposal, commission.currentRate()));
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

    /** Исполнитель сдаёт результат: сделка переходит из «в работе» на приёмку. */
    @Transactional
    public SubmissionResponse submit(UUID executorId, UUID dealId, SubmissionInput input) {
        var deal = deals.lockDeal(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!executorId.equals(deal.getExecutorId())) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Сдать результат может только исполнитель сделки.");
        }
        if (!deal.isInProgress() || deal.isCancelAgreed()) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Сдать результат можно только по сделке в работе.");
        }
        var fileIds = input.fileIds() == null ? List.<UUID>of() : input.fileIds();
        var resultUrl = resultUrl(input.resultUrl());
        if (fileIds.isEmpty() && resultUrl == null) {
            throw new DealRejected(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Приложите файл или укажите ссылку на результат.");
        }
        var submission = submissions.save(new DealSubmission(dealId, input.comment().strip(), resultUrl));
        var files = fileIds.isEmpty() ? List.<FileMeta>of() : fileService.attachDeliverables(executorId, submission.getId(), fileIds);
        deal.submitForReview();
        return submission.response(files);
    }

    /** Заказчик возвращает результат на доработку: комментарий сохраняется в последней сдаче. */
    @Transactional
    public DealResponse requestRevision(UUID customerId, UUID dealId, String comment) {
        var deal = deals.lockDeal(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!customerId.equals(deal.getCustomerId())) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Запросить доработку может только заказчик сделки.");
        }
        if (!deal.isInReview() || deal.isCancelAgreed()) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Доработку можно запросить только по результату на приёмке.");
        }
        var latest = submissions.findFirstByDealIdOrderBySubmittedAtDescIdDesc(dealId)
                .orElseThrow(() -> new IllegalStateException("У сделки на приёмке нет сданного результата."));
        latest.requestRevision(comment.strip());
        deal.returnToWork();
        return respond(List.of(deal)).get(0);
    }

    @Transactional(readOnly = true)
    public List<SubmissionResponse> submissions(CurrentUser viewer, UUID dealId) {
        var deal = deals.findById(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!isParticipant(viewer, deal) || viewer.role() == UserRole.ADMIN && disputes.findByDealId(dealId).isEmpty()) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Результат доступен сторонам сделки и администратору при споре.");
        }
        var list = submissions.findByDealIdOrderBySubmittedAtDescIdDesc(dealId);
        var files = fileService.deliverables(list.stream().map(DealSubmission::getId).toList());
        return list.stream().map(item -> item.response(files.getOrDefault(item.getId(), List.of()))).toList();
    }

    private static String resultUrl(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        var url = value.strip();
        try {
            var uri = new URI(url);
            var scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null && !url.matches(".*\\s.*")) {
                return url;
            }
        } catch (URISyntaxException ignored) {
        }
        throw new DealRejected(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Укажите ссылку, которая начинается с http:// или https://.");
    }

    @Transactional(readOnly = true)
    public Map<UUID, UUID> latestDeals(List<UUID> orderIds) {
        var result = new HashMap<UUID, UUID>();
        for (var deal : deals.findByOrderIds(orderIds)) {
            result.putIfAbsent(deal.getOrderId(), deal.getId());
        }
        return result;
    }

    DealResponse view(Deal deal) {
        return respond(List.of(deal)).get(0);
    }

    boolean isParticipant(CurrentUser viewer, Deal deal) {
        return viewer.role() == UserRole.ADMIN || viewer.id().equals(deal.getCustomerId())
                || viewer.id().equals(deal.getExecutorId());
    }

    private List<DealResponse> respond(List<Deal> list) {
        var byOrder = orders.findAllById(list.stream().map(Deal::getOrderId).distinct().toList()).stream()
                .collect(Collectors.toMap(MarketOrder::getId, Function.identity()));
        var customers = profiles.customerSummaries(list.stream().map(Deal::getCustomerId).distinct().toList());
        var executors = profiles.executorSummaries(list.stream().map(Deal::getExecutorId).distinct().toList());
        var byDeal = disputes.findByDealIdIn(list.stream().map(Deal::getId).toList()).stream()
                .collect(Collectors.toMap(Dispute::getDealId, Function.identity()));
        var attempts = payments.forDeals(byDeal.values().stream().filter(d -> !d.isOpen()).map(Dispute::getDealId).toList());
        var evidence = fileService.evidence(byDeal.values().stream().map(Dispute::getId).toList());
        return list.stream().map(deal -> {
            var dispute = byDeal.get(deal.getId());
            var order = byOrder.get(deal.getOrderId());
            var customer = customers.get(deal.getCustomerId());
            var executor = executors.get(deal.getExecutorId());
            return deal.response(order.getTitle(), order.isNdaRequired(),
                    new DealParty(deal.getCustomerId(), customer == null ? null : customer.fullName()),
                    new DealParty(deal.getExecutorId(), executor == null ? null : executor.displayName()),
                    dispute == null ? null : dispute.response(evidence.getOrDefault(dispute.getId(), List.of()),
                            deal, attempts.getOrDefault(deal.getId(), List.of())));
        }).toList();
    }
}
