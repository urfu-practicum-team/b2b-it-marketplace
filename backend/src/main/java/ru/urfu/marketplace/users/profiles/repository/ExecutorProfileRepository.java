package ru.urfu.marketplace.users.profiles.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import ru.urfu.marketplace.users.profiles.entity.ExecutorProfile;

import java.util.UUID;
import java.util.Optional;

public interface ExecutorProfileRepository extends JpaRepository<ExecutorProfile, UUID> {
    /**
     * Загружает профиль перед изменением сведений или навыков. Блокировка действует до конца
     * транзакции, поэтому изменения одного профиля выполняются последовательно.
     * Для просмотра используйте {@link #findById(Object)}.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ExecutorProfile> findByUserId(UUID userId);
}
