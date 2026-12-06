package ru.urfu.marketplace.market.orders.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;

import java.util.UUID;
import java.util.Optional;
import java.time.Instant;

public interface OrderRepository extends JpaRepository<MarketOrder, UUID>, JpaSpecificationExecutor<MarketOrder> {
    @Query("""
            select o from MarketOrder o where o.customerId = :customerId and o.status <> 'DRAFT'
                and (:status is null or o.status = :status) order by o.createdAt desc, o.id desc
            """)
    Page<MarketOrder> findMine(UUID customerId, String status, Pageable pageable);

    @Query("""
            select count(o) from MarketOrder o where o.customerId = :customerId and o.status <> 'DRAFT'
                and (:status is null or o.status = :status)
                and (o.createdAt > :createdAt or (o.createdAt = :createdAt and o.id > :id))
            """)
    long countBefore(UUID customerId, String status, Instant createdAt, UUID id);

    @Query(value = "select * from orders where id = :id for update", nativeQuery = true)
    Optional<MarketOrder> lockOrder(UUID id);
}
