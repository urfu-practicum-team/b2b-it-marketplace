package ru.urfu.marketplace.market.reviews.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.market.reviews.entity.Review;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface ReviewRepository extends JpaRepository<Review, UUID> {
    boolean existsByDealIdAndAuthorId(UUID dealId, UUID authorId);

    List<Review> findByDealIdOrderByCreatedAtDescIdDesc(UUID dealId);

    Page<Review> findByTargetIdOrderByCreatedAtDescIdDesc(UUID targetId, Pageable pageable);

    int countByTargetId(UUID targetId);

    @Query(value = "select round(avg(rating), 1) from reviews where target_id = :targetId", nativeQuery = true)
    BigDecimal averageRating(UUID targetId);
}
