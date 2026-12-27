package ru.urfu.marketplace.market.disputes.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.market.disputes.entity.Dispute;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DisputeRepository extends JpaRepository<Dispute, UUID> {
    Page<Dispute> findByStatusOrderBySlaDueAtAscIdAsc(String status, Pageable pageable);

    Optional<Dispute> findByDealId(UUID dealId);

    @Query("select s.dealId from Dispute s where s.id = :id")
    Optional<UUID> findDealIdById(UUID id);

    @Query("select count(s) from Dispute s, DealSubmission d where d.id = :submissionId and s.dealId = d.dealId")
    long countForSubmission(UUID submissionId);

    List<Dispute> findByDealIdIn(List<UUID> dealIds);

    @Query("""
            select count(d) from Deal d, Dispute s
            where s.id = :disputeId and s.dealId = d.id and (d.customerId = :userId or d.executorId = :userId)
            """)
    long countParticipant(UUID userId, UUID disputeId);
}
