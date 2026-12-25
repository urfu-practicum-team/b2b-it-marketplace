package ru.urfu.marketplace.market.reviews.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.market.deals.repository.DealRepository;
import ru.urfu.marketplace.market.deals.service.DealService;
import ru.urfu.marketplace.market.reviews.dto.ReviewInput;
import ru.urfu.marketplace.market.reviews.dto.ReviewPage;
import ru.urfu.marketplace.market.reviews.dto.ReviewResponse;
import ru.urfu.marketplace.market.reviews.entity.Review;
import ru.urfu.marketplace.market.reviews.repository.ReviewRepository;
import ru.urfu.marketplace.users.identity.service.CurrentUser;
import ru.urfu.marketplace.users.profiles.dto.ExecutorRating;
import ru.urfu.marketplace.users.profiles.service.ProfileService;

import java.util.List;
import java.util.UUID;

@Service
public class ReviewService {
    private final ReviewRepository reviews;
    private final DealRepository deals;
    private final DealService dealService;
    private final ProfileService profiles;

    public ReviewService(ReviewRepository reviews, DealRepository deals, DealService dealService, ProfileService profiles) {
        this.reviews = reviews;
        this.deals = deals;
        this.dealService = dealService;
        this.profiles = profiles;
    }

    @Transactional
    public ReviewResponse create(UUID customerId, UUID dealId, ReviewInput input) {
        var deal = deals.lockDeal(dealId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!customerId.equals(deal.getCustomerId())) {
            throw new ReviewRejected(HttpStatus.FORBIDDEN, "FORBIDDEN", "Оставить отзыв может только заказчик сделки.");
        }
        if (!deal.isCompleted()) {
            throw new ReviewRejected(HttpStatus.CONFLICT, "INVALID_STATE", "Отзыв можно оставить только по завершённой сделке.");
        }
        if (reviews.existsByDealIdAndAuthorId(dealId, customerId)) {
            throw new ReviewRejected(HttpStatus.CONFLICT, "REVIEW_EXISTS", "Вы уже оставили отзыв по этой сделке.");
        }
        var executorId = deal.getExecutorId();
        var review = reviews.saveAndFlush(new Review(dealId, customerId, executorId, input.rating().shortValueExact(),
                input.comment().strip()));
        profiles.updateRating(executorId,
                () -> new ExecutorRating(reviews.averageRating(executorId), reviews.countByTargetId(executorId)));
        return respond(List.of(review)).get(0);
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> forDeal(CurrentUser viewer, UUID dealId) {
        dealService.get(viewer, dealId);
        return respond(reviews.findByDealIdOrderByCreatedAtDescIdDesc(dealId));
    }

    @Transactional(readOnly = true)
    public ReviewPage forExecutor(UUID executorId, int page, int size) {
        if (profiles.executorSummaries(List.of(executorId)).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var result = reviews.findByTargetIdOrderByCreatedAtDescIdDesc(executorId, PageRequest.of(page, size));
        return new ReviewPage(page, size, result.getTotalElements(), result.getTotalPages(), respond(result.getContent()));
    }

    private List<ReviewResponse> respond(List<Review> list) {
        var authors = profiles.customerSummaries(list.stream().map(Review::getAuthorId).distinct().toList());
        return list.stream().map(review -> {
            var author = authors.get(review.getAuthorId());
            return review.response(author == null ? null : author.fullName());
        }).toList();
    }
}
