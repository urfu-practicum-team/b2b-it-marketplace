package ru.urfu.marketplace.users.verification.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.users.verification.entity.RequestStatus;
import ru.urfu.marketplace.users.verification.entity.VerificationRequest;
import ru.urfu.marketplace.users.verification.dto.VerificationApplicant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VerificationRequestRepository extends JpaRepository<VerificationRequest, UUID> {
    List<VerificationRequest> findByExecutorIdOrderBySubmittedAtDescIdDesc(UUID executorId);

    Page<VerificationRequest> findByStatus(RequestStatus status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<VerificationRequest> findRequestById(UUID id);

    @Query("""
            select new ru.urfu.marketplace.users.verification.dto.VerificationApplicant(u.id, u.fullName, p.headline)
            from ExecutorProfile p join UserAccount u on u.id = p.userId
            where p.userId in :ids
            """)
    List<VerificationApplicant> applicants(List<UUID> ids);
}
