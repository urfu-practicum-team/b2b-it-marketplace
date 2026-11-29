package ru.urfu.marketplace.users.profiles.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import ru.urfu.marketplace.users.profiles.entity.PortfolioItem;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PortfolioItemRepository extends JpaRepository<PortfolioItem, UUID> {
    List<PortfolioItem> findByExecutorIdOrderByCreatedAtDescIdDesc(UUID executorId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PortfolioItem> findItemById(UUID id);
}
