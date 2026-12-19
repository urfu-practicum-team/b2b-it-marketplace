package ru.urfu.marketplace.market.deals.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.market.deals.entity.DealSubmission;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DealSubmissionRepository extends JpaRepository<DealSubmission, UUID> {
    List<DealSubmission> findByDealIdOrderBySubmittedAtDescIdDesc(UUID dealId);

    Optional<DealSubmission> findFirstByDealIdOrderBySubmittedAtDescIdDesc(UUID dealId);

    @Query("""
            select count(d) from Deal d, DealSubmission s
            where s.id = :submissionId and s.dealId = d.id and (d.customerId = :userId or d.executorId = :userId)
            """)
    long countParticipant(UUID userId, UUID submissionId);
}
