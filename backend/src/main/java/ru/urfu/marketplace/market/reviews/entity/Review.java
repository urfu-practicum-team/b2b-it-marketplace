package ru.urfu.marketplace.market.reviews.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import ru.urfu.marketplace.market.reviews.dto.ReviewAuthor;
import ru.urfu.marketplace.market.reviews.dto.ReviewResponse;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "reviews")
public class Review {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID dealId;
    private UUID authorId;
    private UUID targetId;
    private short rating;
    private String comment;
    private Instant createdAt;

    protected Review() {}

    public Review(UUID dealId, UUID authorId, UUID targetId, short rating, String comment) {
        this.dealId = dealId;
        this.authorId = authorId;
        this.targetId = targetId;
        this.rating = rating;
        this.comment = comment;
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getAuthorId() { return authorId; }

    public ReviewResponse response(String authorName) {
        return new ReviewResponse(id, dealId, new ReviewAuthor(authorId, authorName), targetId, rating, comment, createdAt);
    }
}
