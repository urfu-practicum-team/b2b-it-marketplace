package ru.urfu.marketplace.files.access.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.files.access.entity.StoredFile;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface StoredFileRepository extends JpaRepository<StoredFile, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from StoredFile f where f.id in :ids or f.portfolioItemId = :itemId order by f.id")
    List<StoredFile> lockAttachments(UUID itemId, Collection<UUID> ids);

    List<StoredFile> findByPortfolioItemIdInAndPurposeOrderByCreatedAtAscIdAsc(Collection<UUID> itemIds, String purpose);
}
