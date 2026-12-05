package ru.urfu.marketplace.market.orders.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.market.orders.dto.OrderInput;
import ru.urfu.marketplace.market.orders.dto.OrderResponse;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.orders.repository.OrderRepository;
import ru.urfu.marketplace.users.profiles.dto.SkillResponse;
import ru.urfu.marketplace.users.profiles.service.ProfileService;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class OrderService {
    private final OrderRepository orders;
    private final ProfileService profiles;

    public OrderService(OrderRepository orders, ProfileService profiles) {
        this.orders = orders;
        this.profiles = profiles;
    }

    public OrderResponse publish(UUID customerId, OrderInput input) {
        if (!input.deadlineAt().isAfter(java.time.LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Выберите будущую дату.");
        }
        if (input.budgetMax() != null && input.budgetMax().compareTo(input.budgetMin()) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Верхняя граница бюджета ниже нижней.");
        }
        var order = new MarketOrder(customerId, input);
        var skills = skills(order);
        if (order.hasSkills() && !skills.stream().map(SkillResponse::id).toList().containsAll(input.skillIds())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестный навык.");
        }
        return orders.save(order).response(skills);
    }

    private List<SkillResponse> skills(MarketOrder order) {
        return order.hasSkills() ? profiles.skills(null) : List.of();
    }
}
