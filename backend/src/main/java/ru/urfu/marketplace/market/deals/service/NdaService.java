package ru.urfu.marketplace.market.deals.service;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.market.deals.dto.DealParty;
import ru.urfu.marketplace.market.deals.dto.NdaResponse;
import ru.urfu.marketplace.market.deals.entity.Deal;
import ru.urfu.marketplace.market.deals.entity.NdaAgreement;
import ru.urfu.marketplace.market.deals.repository.DealRepository;
import ru.urfu.marketplace.market.deals.repository.NdaRepository;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class NdaService {
    private static final String VERSION = "v1";
    private static final Pattern FIELD = Pattern.compile("\\{\\{(\\w+)}}");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")
            .withZone(ZoneId.of("Europe/Moscow"));

    private final DealRepository deals;
    private final DealService dealService;
    private final NdaRepository agreements;
    private final String template;

    public NdaService(DealRepository deals, DealService dealService, NdaRepository agreements) throws IOException {
        this.deals = deals;
        this.dealService = dealService;
        this.agreements = agreements;
        template = new ClassPathResource("nda/nda_template_" + VERSION + ".txt")
                .getContentAsString(StandardCharsets.UTF_8).strip();
    }

    @Transactional(readOnly = true)
    public NdaResponse get(UUID viewer, UUID dealId) {
        var deal = findDeal(dealId);
        if (!viewer.equals(deal.getCustomerId()) && !viewer.equals(deal.getExecutorId())) {
            throw forbidden();
        }
        return agreements.findByDealId(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND))
                .response();
    }

    @Transactional(readOnly = true)
    public String preview(CurrentUser customer, UUID dealId) {
        return render(customer, findDeal(dealId), Instant.now());
    }

    @Transactional
    public NdaResponse send(CurrentUser customer, UUID dealId, String ifMatch) {
        var deal = deals.lockDeal(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var now = Instant.now();
        var body = render(customer, deal, now);
        if (ifMatch != null && !ifMatch.equals(tag(body))) {
            throw new DealRejected(HttpStatus.PRECONDITION_FAILED, "PREVIEW_CHANGED", "Проверьте обновлённый текст NDA.");
        }
        return agreements.save(new NdaAgreement(dealId, VERSION, body, now)).response();
    }

    @Transactional
    public NdaResponse decide(UUID executor, UUID dealId, String status) {
        var deal = deals.lockDeal(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!executor.equals(deal.getExecutorId())) {
            throw forbidden();
        }
        var nda = agreements.findByDealId(dealId).orElseThrow(() ->
                new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "NDA ещё не направлен."));
        if (!nda.decide(status)) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Решение по NDA уже принято.");
        }
        return nda.response();
    }

    private Deal findDeal(UUID dealId) {
        return deals.findById(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private DealRejected forbidden() {
        return new DealRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Нет доступа к этой операции с NDA.");
    }

    private String render(CurrentUser customer, Deal deal, Instant now) {
        if (!customer.id().equals(deal.getCustomerId())) {
            throw forbidden();
        }
        if (agreements.existsByDealId(deal.getId())) {
            throw new DealRejected(HttpStatus.CONFLICT, "INVALID_STATE", "NDA уже направлен.");
        }
        var data = dealService.get(customer, deal.getId());
        var fields = Map.of("deal_id", deal.getId().toString(), "date", DATE.format(now),
                "customer", name(data.customer()), "executor", name(data.executor()), "order_title", data.orderTitle());
        return FIELD.matcher(template).replaceAll(match -> Matcher.quoteReplacement(fields.get(match.group(1))));
    }

    private String name(DealParty party) {
        return party.name() == null || party.name().isBlank() ? party.id().toString() : party.name();
    }

    // Дата или данные сторон могут измениться между просмотром и отправкой.
    public static String tag(String body) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(digest) + "\"";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
