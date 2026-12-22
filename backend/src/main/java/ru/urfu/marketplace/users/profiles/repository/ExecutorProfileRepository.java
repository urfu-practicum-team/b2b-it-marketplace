package ru.urfu.marketplace.users.profiles.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.users.profiles.entity.ExecutorProfile;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface ExecutorProfileRepository extends JpaRepository<ExecutorProfile, UUID> {
    boolean existsByUserIdAndVerificationStatus(UUID userId, String verificationStatus);

    @Query("""
            select p from ExecutorProfile p join UserAccount u on u.id = p.userId
            where u.status = ACTIVE and u.role = EXECUTOR
              and (:minExperienceYears is null or p.experienceYears >= :minExperienceYears)
              and (:maxHourlyRate is null or p.hourlyRate <= :maxHourlyRate)
              and (:minRating is null or (p.ratingCount > 0 and p.ratingAvg >= :minRating))
              and (:verifiedOnly = false or p.verificationStatus = 'VERIFIED')
              and (:skillCount = 0 or :skillCount = (
                  select count(s.skill.id) from ExecutorProfile candidate join candidate.skills s
                  where candidate.userId = p.userId and (s.skill.id in :junior
                    or (s.skill.id in :middle and s.level in (MIDDLE, SENIOR))
                    or (s.skill.id in :senior and s.level = SENIOR))))
            """)
    Page<ExecutorProfile> catalog(Set<Short> junior, Set<Short> middle, Set<Short> senior,
                                  long skillCount, Short minExperienceYears, BigDecimal maxHourlyRate,
                                  BigDecimal minRating, boolean verifiedOnly, Pageable pageable);

    @Modifying
    @Query(value = "update executor_profiles set rating_avg = :average, rating_count = :count where user_id = :userId",
            nativeQuery = true)
    void updateRating(UUID userId, BigDecimal average, int count);

    /**
     * Загружает профиль перед изменением сведений или навыков. Блокировка действует до конца
     * транзакции, поэтому изменения одного профиля выполняются последовательно.
     * Для просмотра используйте {@link #findById(Object)}.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ExecutorProfile> findByUserId(UUID userId);
}
