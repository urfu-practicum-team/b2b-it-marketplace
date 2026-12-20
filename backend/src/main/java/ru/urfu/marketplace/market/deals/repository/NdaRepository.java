package ru.urfu.marketplace.market.deals.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.urfu.marketplace.market.deals.entity.NdaAgreement;

import java.util.Optional;
import java.util.UUID;

public interface NdaRepository extends JpaRepository<NdaAgreement, UUID> {
    Optional<NdaAgreement> findByDealId(UUID dealId);
    boolean existsByDealId(UUID dealId);
}
