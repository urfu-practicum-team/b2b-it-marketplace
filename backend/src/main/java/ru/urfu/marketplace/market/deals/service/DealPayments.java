package ru.urfu.marketplace.market.deals.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.deals.dto.DepositResponse;
import ru.urfu.marketplace.market.deals.entity.Deal;
import ru.urfu.marketplace.market.deals.repository.DealRepository;
import ru.urfu.marketplace.market.deals.repository.DealSubmissionRepository;
import ru.urfu.marketplace.market.disputes.entity.Dispute;
import ru.urfu.marketplace.market.disputes.repository.DisputeRepository;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.orders.repository.OrderRepository;
import ru.urfu.marketplace.payments.ledger.dto.PaymentSettled;
import ru.urfu.marketplace.payments.ledger.dto.PaymentView;
import ru.urfu.marketplace.payments.ledger.service.PaymentService;
import ru.urfu.marketplace.payments.provider.service.PaymentProviderFailure;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.util.List;
import java.util.UUID;

import static ru.urfu.marketplace.payments.provider.service.PaymentProvider.DEPOSIT;
import static ru.urfu.marketplace.payments.provider.service.PaymentProvider.PAYOUT;
import static ru.urfu.marketplace.payments.provider.service.PaymentProvider.REFUND;

@Service
public class DealPayments {
    private static final Logger log = LoggerFactory.getLogger(DealPayments.class);

    private final DealRepository deals;
    private final OrderRepository orders;
    private final DealSubmissionRepository submissions;
    private final DealService dealService;
    private final PaymentService payments;
    private final DisputeRepository disputes;

    public DealPayments(DealRepository deals, OrderRepository orders, DealSubmissionRepository submissions,
                        DealService dealService, PaymentService payments, DisputeRepository disputes) {
        this.disputes = disputes;
        this.deals = deals;
        this.orders = orders;
        this.submissions = submissions;
        this.dealService = dealService;
        this.payments = payments;
    }

    @Transactional(readOnly = true)
    public List<PaymentView> list(CurrentUser viewer, UUID dealId) {
        var deal = deals.findById(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireParticipant(viewer, deal);
        return payments.forDeal(dealId);
    }

    @Transactional
    public List<PaymentView> sync(CurrentUser viewer, UUID dealId) {
        var deal = lock(dealId);
        requireParticipant(viewer, deal);
        return payments.sync(dealId);
    }

    @Transactional
    public DepositResponse deposit(UUID customerId, UUID dealId) {
        var deal = lock(dealId);
        if (!customerId.equals(deal.getCustomerId())) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Оплатить сделку может только её заказчик.");
        }
        if (!deal.isPendingFunding()) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Сделка уже оплачена или закрыта.");
        }
        var started = payments.deposit(dealId, deal.getAmount(), deal.executorPayout(), description(deal));
        return new DepositResponse(started.payment(), started.confirmationUrl(), dealService.view(deal));
    }

    @Transactional
    public DealResponse accept(UUID customerId, UUID dealId) {
        var deal = lock(dealId);
        if (!customerId.equals(deal.getCustomerId())) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Принять результат может только заказчик сделки.");
        }
        if (!deal.isInReview() || deal.isCancelAgreed()) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Принять можно только результат на приёмке.");
        }
        submissions.findFirstByDealIdOrderBySubmittedAtDescIdDesc(dealId)
                .orElseThrow(() -> new IllegalStateException("У сделки на приёмке нет сданного результата."))
                .accept();
        deal.accept();
        startPayout(deal);
        return dealService.view(deal);
    }

    @Transactional
    public DealResponse changePayoutAccount(UUID executorId, UUID dealId, String account) {
        var deal = lock(dealId);
        if (!executorId.equals(deal.getExecutorId())) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Реквизиты для выплаты указывает исполнитель сделки.");
        }
        if (deal.isClosed() || payments.live(dealId, PAYOUT).isPresent()) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Выплата уже выполняется или сделка закрыта.");
        }
        deal.changePayoutAccount(account);
        if (deal.isDisputed()) {
            var dispute = disputes.findByDealId(dealId).orElseThrow();
            if (dispute.isPayout()) {
                executeResolution(deal, dispute);
            }
        } else {
            startPayout(deal);
        }
        return dealService.view(deal);
    }

    @Transactional
    public DealResponse retryPayout(CurrentUser user, UUID dealId) {
        var deal = lock(dealId);
        requireParty(user, deal);
        if (!deal.isAccepted()) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Выплата доступна только по принятому результату.");
        }
        if (deal.getPayoutAccount() == null) {
            throw new DealRejected(HttpStatus.CONFLICT, "PAYOUT_ACCOUNT_MISSING", "Исполнитель ещё не указал кошелёк для выплаты.");
        }
        startPayout(deal);
        return dealService.view(deal);
    }

    @Transactional
    public DealResponse cancel(CurrentUser user, UUID dealId) {
        var deal = lock(dealId);
        requireParty(user, deal);
        if (deal.isPendingFunding() && cancelUnpaid(user, deal)) {
            return dealService.view(deal);
        }
        if (!deal.isFundedAndOpen()) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Сделку после приёмки результата отменить нельзя.");
        }
        if (deal.isCancelAgreed()) {
            startRefund(deal);
        } else if (deal.getCancelRequestedBy() == null) {
            deal.requestCancel(user.id());
        } else if (!deal.getCancelRequestedBy().equals(user.id())) {
            deal.agreeCancel();
            startRefund(deal);
        }
        return dealService.view(deal);
    }

    @Transactional
    public DealResponse withdrawCancel(CurrentUser user, UUID dealId) {
        var deal = lock(dealId);
        requireParty(user, deal);
        if (deal.isCancelAgreed() || !user.id().equals(deal.getCancelRequestedBy())) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Нет вашего запроса на отмену, который можно отозвать.");
        }
        deal.withdrawCancel();
        return dealService.view(deal);
    }

    /** Вызывается с блокировкой сделки в транзакции принятия решения или повтора. */
    public void executeResolution(Deal deal, Dispute dispute) {
        if (!deal.isDisputed() || !deal.getId().equals(dispute.getDealId()) || dispute.isOpen()) {
            throw new IllegalStateException("Нет решения по спору для этой сделки.");
        }
        if (dispute.isPayout()) {
            if (deal.getPayoutAccount() != null) {
                sendPayout(deal);
            }
        } else {
            startRefund(deal);
        }
    }

    @EventListener
    @Transactional
    public void settled(PaymentSettled event) {
        var deal = lock(event.dealId());
        if (!event.succeeded()) {
            return;
        }
        if (deal.isDisputed()) {
            var dispute = disputes.findByDealId(event.dealId()).orElseThrow();
            String allowed = dispute.isPayout() ? PAYOUT : REFUND;
            if (dispute.isOpen() || !allowed.equals(event.type())) {
                return;
            }
        }
        switch (event.type()) {
            case DEPOSIT -> {
                if (deal.isPendingFunding()) {
                    deal.fund();
                }
            }
            case PAYOUT -> {
                if (deal.isAccepted() || deal.isDisputed()) {
                    deal.complete();
                    order(deal).complete();
                }
            }
            case REFUND -> {
                if (deal.isDisputed() || deal.isCancelAgreed() && !deal.isClosed()) {
                    deal.cancel();
                    order(deal).cancel();
                }
            }
            default -> throw new IllegalStateException("Неизвестный тип операции: " + event.type());
        }
    }

    private boolean cancelUnpaid(CurrentUser user, Deal deal) {
        if (!user.id().equals(deal.getCustomerId())) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Неоплаченную сделку отменяет заказчик.");
        }
        if (payments.live(deal.getId(), DEPOSIT).isPresent()) {
            payments.sync(deal.getId());
            if (!deal.isPendingFunding()) {
                return false;
            }
            if (payments.live(deal.getId(), DEPOSIT).isPresent()) {
                throw new DealRejected(HttpStatus.CONFLICT, "PAYMENT_IN_PROGRESS",
                        "Оплата ещё выполняется. Дождитесь её завершения и повторите отмену.");
            }
        }
        deal.cancel();
        order(deal).cancel();
        return true;
    }

    private void startPayout(Deal deal) {
        if (!deal.isAccepted() || deal.getPayoutAccount() == null) {
            return;
        }
        sendPayout(deal);
    }

    private void sendPayout(Deal deal) {
        try {
            payments.payout(deal.getId(), deal.executorPayout(), deal.getPayoutAccount(), description(deal));
        } catch (PaymentProviderFailure error) {
            log.warn("Выплата по сделке {} не начата: {}", deal.getId(), error.getMessage());
        }
    }

    private void startRefund(Deal deal) {
        try {
            payments.refund(deal.getId(), deal.getAmount(), deal.executorPayout(), description(deal));
        } catch (PaymentProviderFailure error) {
            log.warn("Возврат по сделке {} не начат: {}", deal.getId(), error.getMessage());
        }
    }

    private Deal lock(UUID dealId) {
        return deals.lockDeal(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private MarketOrder order(Deal deal) {
        return orders.findById(deal.getOrderId()).orElseThrow();
    }

    private String description(Deal deal) {
        return "Сделка по заданию «" + order(deal).getTitle() + "»";
    }

    private void requireParticipant(CurrentUser viewer, Deal deal) {
        if (!dealService.isParticipant(viewer, deal)) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Сделка доступна только её участникам и администратору.");
        }
    }

    private void requireParty(CurrentUser user, Deal deal) {
        if (!user.id().equals(deal.getCustomerId()) && !user.id().equals(deal.getExecutorId())) {
            throw new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Действие доступно только сторонам сделки.");
        }
    }
}
