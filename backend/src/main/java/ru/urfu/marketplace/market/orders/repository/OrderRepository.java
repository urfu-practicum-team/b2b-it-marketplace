package ru.urfu.marketplace.market.orders.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;

import java.util.UUID;

public interface OrderRepository extends JpaRepository<MarketOrder, UUID> {
}
