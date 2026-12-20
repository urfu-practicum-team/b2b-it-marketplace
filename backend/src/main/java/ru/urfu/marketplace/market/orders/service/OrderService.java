package ru.urfu.marketplace.market.orders.service;

import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.market.deals.service.DealService;
import ru.urfu.marketplace.market.orders.dto.OrderInput;
import ru.urfu.marketplace.market.orders.dto.OrderPage;
import ru.urfu.marketplace.market.orders.dto.OrderResponse;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.orders.repository.OrderRepository;
import ru.urfu.marketplace.market.proposals.service.ProposalService;
import ru.urfu.marketplace.users.profiles.dto.SkillResponse;
import ru.urfu.marketplace.users.profiles.service.ProfileService;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional
public class OrderService {
    private static final Set<String> CATEGORIES = Set.of("Разработка сайтов", "Интеграции и автоматизация",
            "Данные и аналитика", "Инфраструктура", "Тестирование", "Другое");
    private static final Set<String> STATUSES = Set.of("PUBLISHED", "IN_PROGRESS", "COMPLETED", "CANCELLED", "BLOCKED");
    private final OrderRepository orders;
    private final ProfileService profiles;
    private final ProposalService proposals;
    private final DealService deals;

    public OrderService(OrderRepository orders, ProfileService profiles, ProposalService proposals, DealService deals) {
        this.orders = orders;
        this.profiles = profiles;
        this.proposals = proposals;
        this.deals = deals;
    }

    public OrderResponse publish(UUID customerId, OrderInput input) {
        var skills = validate(input, null);
        var order = orders.save(new MarketOrder(customerId, input));
        return order.response(skills, true, profiles.customerSummaries(List.of(customerId)).get(customerId), 0, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrderPage mine(UUID customerId, String status, int page, int size, UUID focusId) {
        if (status != null && !STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестный статус задания.");
        }
        if (focusId != null) {
            var order = owned(customerId, focusId, false);
            if (status != null && !status.equals(order.getStatus())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            page = Math.toIntExact(orders.countBefore(customerId, status, order.getCreatedAt(), focusId) / size);
        }
        var result = orders.findMine(customerId, status, PageRequest.of(page, size));
        return orderPage(result, customerId);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrderPage published(UUID viewer, String search, String category, Set<Short> skillIds, BigDecimal budgetFrom,
                               BigDecimal budgetTo, String sort, int page, int size) {
        if (budgetFrom != null && budgetTo != null && budgetFrom.compareTo(budgetTo) > 0) {
            throw new InvalidOrderField("budgetTo", "Верхняя граница бюджета ниже нижней.");
        }
        Specification<MarketOrder> published = (order, query, cb) -> {
            if (query.getResultType() != Long.class) {
                var ordering = switch (sort) {
                    case "publishedAt,desc" -> cb.desc(order.get("publishedAt"));
                    case "budgetMax,desc" -> cb.desc(cb.<BigDecimal>coalesce().value(order.<BigDecimal>get("budgetMax"))
                            .value(order.<BigDecimal>get("budgetMin")).value(BigDecimal.valueOf(-1)));
                    case "deadlineAt,asc" -> cb.asc(order.get("deadlineAt"));
                    default -> throw new InvalidOrderField("sort", "Неизвестный порядок сортировки.");
                };
                query.orderBy(ordering, cb.desc(order.get("id")));
            }
            var conditions = new ArrayList<Predicate>();
            conditions.add(cb.equal(order.get("status"), "PUBLISHED"));
            if (search != null && !search.isBlank()) {
                var term = search.strip().toLowerCase(Locale.ROOT);
                conditions.add(cb.or(cb.gt(cb.locate(cb.lower(order.get("title")), term), 0),
                        cb.gt(cb.locate(cb.lower(order.get("description")), term), 0)));
            }
            if (category != null && !category.isBlank()) {
                conditions.add(cb.equal(order.get("category"), category.strip()));
            }
            if (skillIds != null) {
                for (var skill : skillIds) {
                    conditions.add(cb.isMember(skill, order.get("skillIds")));
                }
            }
            if (budgetFrom != null) {
                conditions.add(cb.or(cb.greaterThanOrEqualTo(order.get("budgetMax"), budgetFrom),
                        cb.and(cb.isNull(order.get("budgetMax")), cb.isNotNull(order.get("budgetMin")))));
            }
            if (budgetTo != null) {
                conditions.add(cb.or(cb.lessThanOrEqualTo(order.get("budgetMin"), budgetTo),
                        cb.and(cb.isNull(order.get("budgetMin")), cb.isNotNull(order.get("budgetMax")))));
            }
            return cb.and(conditions.toArray(Predicate[]::new));
        };
        return orderPage(orders.findAll(published, PageRequest.of(page, size)), viewer);
    }

    @Transactional(readOnly = true)
    public OrderResponse published(UUID viewer, UUID id) {
        var order = orders.findById(id).filter(MarketOrder::isPublished)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return response(order, viewer);
    }

    private OrderPage orderPage(Page<MarketOrder> result, UUID viewer) {
        var skills = result.stream().anyMatch(MarketOrder::hasSkills) ? profiles.skills(null) : List.<SkillResponse>of();
        var items = responses(result.getContent(), skills, viewer);
        return new OrderPage(result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages(), items);
    }

    private List<OrderResponse> responses(List<MarketOrder> records, List<SkillResponse> skills, UUID viewer) {
        if (records.isEmpty()) {
            return List.of();
        }
        var customers = profiles.customerSummaries(records.stream().map(MarketOrder::getCustomerId).distinct().toList());
        var ids = records.stream().map(MarketOrder::getId).toList();
        var counts = proposals.counts(ids);
        var orderDeals = deals.latestDeals(ids);
        return records.stream().map(order -> order.response(skills, order.getCustomerId().equals(viewer),
                customers.get(order.getCustomerId()), counts.getOrDefault(order.getId(), 0L), orderDeals.get(order.getId())))
                .toList();
    }

    private OrderResponse response(MarketOrder order, UUID viewer) {
        return responses(List.of(order), order.hasSkills() ? profiles.skills(null) : List.of(), viewer).getFirst();
    }

    @Transactional(readOnly = true)
    public OrderResponse mine(UUID customerId, UUID id) {
        var order = owned(customerId, id, false);
        return response(order, customerId);
    }

    public OrderResponse edit(UUID customerId, UUID id, OrderInput input) {
        var order = owned(customerId, id, true);
        var skills = validate(input, order.getCategory());
        order.update(input);
        return responses(List.of(order), skills, customerId).getFirst();
    }

    public OrderResponse cancel(UUID customerId, UUID id) {
        var order = owned(customerId, id, true);
        order.cancel();
        return response(order, customerId);
    }

    private MarketOrder owned(UUID customerId, UUID id, boolean forChange) {
        var record = forChange ? orders.lockOrder(id) : orders.findById(id);
        var order = record.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!order.getCustomerId().equals(customerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if ("DRAFT".equals(order.getStatus())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (forChange && !order.isPublished()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Изменить можно только опубликованное задание.");
        }
        return order;
    }

    private List<SkillResponse> validate(OrderInput input, String previousCategory) {
        if (!input.category().equals(previousCategory) && !CATEGORIES.contains(input.category())) {
            throw new InvalidOrderField("category", "Выберите категорию из списка.");
        }
        if (!input.deadlineAt().isAfter(LocalDate.now())) {
            throw new InvalidOrderField("deadlineAt", "Выберите будущую дату.");
        }
        if (input.budgetMax() != null && input.budgetMax().compareTo(input.budgetMin()) < 0) {
            throw new InvalidOrderField("budgetMax", "Верхняя граница бюджета ниже нижней.");
        }
        if (input.skillIds() == null || input.skillIds().isEmpty()) {
            return List.of();
        }
        var skills = profiles.skills(null);
        if (!skills.stream().map(SkillResponse::id).toList().containsAll(input.skillIds())) {
            throw new InvalidOrderField("skillIds", "Выберите навыки из справочника.");
        }
        return skills;
    }
}
