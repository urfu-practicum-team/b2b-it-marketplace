package ru.urfu.marketplace.market.deals.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.market.deals.entity.Deal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DealRepository extends JpaRepository<Deal, UUID> {
    interface OrderDeal {
        UUID getOrderId();
        UUID getId();
    }

    @Query("select d.orderId as orderId, d.id as id from Deal d where d.orderId in :orderIds order by d.createdAt desc, d.id")
    List<OrderDeal> findByOrderIds(List<UUID> orderIds);

    @Query("""
            select d from Deal d where (d.customerId = :userId or d.executorId = :userId)
                and (:status is null or d.status = :status) order by d.createdAt desc, d.id
            """)
    Page<Deal> findMine(UUID userId, String status, Pageable pageable);

    @Query(value = "select * from deals where id = :id for update", nativeQuery = true)
    Optional<Deal> lockDeal(UUID id);
}
