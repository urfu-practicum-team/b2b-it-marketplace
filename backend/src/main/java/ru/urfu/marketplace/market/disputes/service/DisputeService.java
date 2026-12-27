package ru.urfu.marketplace.market.disputes.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.files.access.service.FileService;
import ru.urfu.marketplace.market.deals.entity.Deal;
import ru.urfu.marketplace.market.deals.repository.DealRepository;
import ru.urfu.marketplace.market.deals.service.DealPayments;
import ru.urfu.marketplace.market.disputes.dto.DisputeInput;
import ru.urfu.marketplace.market.disputes.dto.DisputePage;
import ru.urfu.marketplace.market.disputes.dto.DisputeResolutionInput;
import ru.urfu.marketplace.market.disputes.dto.DisputeResponse;
import ru.urfu.marketplace.market.disputes.entity.Dispute;
import ru.urfu.marketplace.market.disputes.repository.DisputeRepository;
import ru.urfu.marketplace.payments.ledger.service.PaymentService;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static ru.urfu.marketplace.payments.provider.service.PaymentProvider.PAYOUT;

@Service
public class DisputeService {
    private final DisputeRepository disputes;
    private final DealRepository deals;
    private final FileService files;
    private final PaymentService payments;
    private final DealPayments dealPayments;

    public DisputeService(DisputeRepository disputes, DealRepository deals, FileService files,
                          PaymentService payments, DealPayments dealPayments) {
        this.dealPayments = dealPayments;
        this.disputes = disputes;
        this.deals = deals;
        this.files = files;
        this.payments = payments;
    }

    @Transactional(readOnly = true)
    public DisputePage queue(String status, int page, int size) {
        if (!"OPEN".equals(status) && !"RESOLVED".equals(status)) {
            throw new DisputeRejected(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Неизвестный статус спора.");
        }
        var result = disputes.findByStatusOrderBySlaDueAtAscIdAsc(status, PageRequest.of(page, size));
        var evidence = files.evidence(result.stream().map(Dispute::getId).toList());
        var ids = result.stream().filter(d -> !d.isOpen()).map(Dispute::getDealId).toList();
        var byId = deals.findAllById(ids).stream().collect(Collectors.toMap(Deal::getId, Function.identity()));
        var attempts = payments.forDeals(ids);
        var items = result.stream().map(item -> item.response(evidence.getOrDefault(item.getId(), List.of()),
                byId.get(item.getDealId()), attempts.getOrDefault(item.getDealId(), List.of()))).toList();
        return new DisputePage(page, size, result.getTotalElements(), result.getTotalPages(), items);
    }

    @Transactional
    public DisputeResponse resolve(UUID adminId, UUID id, DisputeResolutionInput input) {
        var deal = lockDeal(id);
        var dispute = disputes.findById(id).orElseThrow();
        if (!dispute.isOpen()) {
            throw new DisputeRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Решение по спору уже принято.");
        }
        dispute.resolve(adminId, input.resolution(), input.comment().strip());
        return execute(deal, dispute);
    }

    @Transactional
    public DisputeResponse retry(UUID id) {
        var deal = lockDeal(id);
        var dispute = disputes.findById(id).orElseThrow();
        if (!dispute.canRetry(deal, payments.forDeal(deal.getId()))) {
            throw new DisputeRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Повтор доступен только после ошибки.");
        }
        return execute(deal, dispute);
    }

    private Deal lockDeal(UUID id) {
        return disputes.findDealIdById(id).flatMap(deals::lockDeal)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private DisputeResponse execute(Deal deal, Dispute dispute) {
        dealPayments.executeResolution(deal, dispute);
        return dispute.response(files.evidence(List.of(dispute.getId())).getOrDefault(dispute.getId(), List.of()),
                deal, payments.forDeal(deal.getId()));
    }

    // Сохраняем результат сверки, даже если платёж уже прошёл и открыть спор нельзя.
    @Transactional(noRollbackFor = DisputeRejected.class)
    public DisputeResponse open(UUID userId, UUID dealId, DisputeInput input) {
        var deal = deals.lockDeal(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!userId.equals(deal.getCustomerId()) && !userId.equals(deal.getExecutorId())) {
            throw new DisputeRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Открыть спор могут только стороны сделки.");
        }
        if (deal.isCancelAgreed() || !(deal.isFundedAndOpen() || deal.isAccepted())) {
            throw new DisputeRejected(HttpStatus.CONFLICT, "INVALID_STATE", "В текущем статусе сделки открыть спор нельзя.");
        }
        if (payments.live(dealId, PAYOUT).isPresent()) {
            payments.sync(dealId);
            if (deal.isCompleted() || payments.live(dealId, PAYOUT).isPresent()) {
                throw new DisputeRejected(HttpStatus.CONFLICT, "PAYOUT_IN_PROGRESS",
                        "Выплата уже передана платёжной системе. Остановить её нельзя.");
            }
        }
        var dispute = disputes.save(new Dispute(dealId, userId, input.reason().strip()));
        var evidence = input.fileIds() == null || input.fileIds().isEmpty() ? List.<FileMeta>of()
                : files.attachEvidence(userId, dispute.getId(), input.fileIds());
        deal.dispute();
        return dispute.response(evidence, deal, List.of());
    }
}
