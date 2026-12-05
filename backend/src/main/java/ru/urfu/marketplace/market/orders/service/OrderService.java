package ru.urfu.marketplace.market.orders.service;

import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.market.orders.dto.OrderInput;
import ru.urfu.marketplace.market.orders.dto.OrderPage;
import ru.urfu.marketplace.market.orders.dto.OrderResponse;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.orders.repository.OrderRepository;
import ru.urfu.marketplace.users.profiles.dto.SkillResponse;
import ru.urfu.marketplace.users.profiles.service.ProfileService;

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

    public OrderService(OrderRepository orders, ProfileService profiles) {
        this.orders = orders;
        this.profiles = profiles;
    }

    public OrderResponse publish(UUID customerId, OrderInput input) {
        var skills = validate(input, null);
        return orders.save(new MarketOrder(customerId, input)).response(skills);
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
        var skills = result.stream().anyMatch(MarketOrder::hasSkills) ? profiles.skills(null) : List.<SkillResponse>of();
        var items = result.stream().map(order -> order.response(skills)).toList();
        return new OrderPage(page, size, result.getTotalElements(), result.getTotalPages(), items);
    }

    @Transactional(readOnly = true)
    public OrderResponse mine(UUID customerId, UUID id) {
        var order = owned(customerId, id, false);
        return order.response(order.hasSkills() ? profiles.skills(null) : List.of());
    }

    public OrderResponse edit(UUID customerId, UUID id, OrderInput input) {
        var order = owned(customerId, id, true);
        var skills = validate(input, order.getCategory());
        order.update(input);
        return order.response(skills);
    }

    public OrderResponse cancel(UUID customerId, UUID id) {
        var order = owned(customerId, id, true);
        order.cancel();
        return order.response(order.hasSkills() ? profiles.skills(null) : List.of());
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
