package ru.urfu.marketplace.market.proposals.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ru.urfu.marketplace.market.proposals.entity.Proposal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProposalRepository extends JpaRepository<Proposal, UUID> {
    boolean existsByOrderIdAndExecutorIdAndStatus(UUID orderId, UUID executorId, String status);

    @Query("""
            select p from Proposal p where p.order.id = :orderId and (:status is null or p.status = :status)
            order by p.createdAt desc, p.id
            """)
    List<Proposal> forOrder(UUID orderId, String status);

    @Query("select p.order.id from Proposal p where p.id = :id")
    Optional<UUID> orderIdOf(UUID id);

    interface OrderCount {
        UUID getOrderId();
        long getTotal();
    }

    @Query("select p.order.id as orderId, count(p) as total from Proposal p where p.order.id in :ids group by p.order.id")
    List<OrderCount> counts(List<UUID> ids);

    @Query(value = """
            select p from Proposal p join fetch p.order where p.executorId = :executorId
            and (:status is null or p.status = :status) order by p.createdAt desc, p.id
            """, countQuery = """
            select count(p) from Proposal p where p.executorId = :executorId and (:status is null or p.status = :status)
            """)
    Page<Proposal> findMine(UUID executorId, String status, Pageable pageable);
}
