package ru.urfu.marketplace.payments.ledger.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.payments.ledger.entity.Payment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findByDealIdOrderByCreatedAtDescIdDesc(UUID dealId);

    List<Payment> findByDealIdInOrderByCreatedAtDescIdDesc(List<UUID> dealIds);

    @Query("select p from Payment p where p.dealId = :dealId and p.type = :type and p.status <> 'CANCELED'")
    Optional<Payment> findLive(UUID dealId, String type);

    long countByDealIdAndType(UUID dealId, String type);

    Optional<Payment> findByProviderAndProviderPaymentId(String provider, String providerPaymentId);

    @Query("select p.dealId from Payment p where p.provider = :provider and p.providerPaymentId = :providerPaymentId and p.type = :type")
    Optional<UUID> findDealIdByProviderPaymentId(String provider, String type, String providerPaymentId);

    @Query("select p.dealId from Payment p where p.id = :id")
    Optional<UUID> findDealIdById(UUID id);

    @Query("select p.id from Payment p where p.status = 'PENDING' and p.createdAt < :before order by p.createdAt")
    List<UUID> findPendingBefore(Instant before);

    @Query(value = "select cast(id as varchar) from deals where id = :dealId for update", nativeQuery = true)
    Optional<String> lockOwningDeal(UUID dealId);
}
