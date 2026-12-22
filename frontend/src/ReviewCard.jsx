import { formatDateTime } from './deals.js'

export default function ReviewCard({ review }) {
  return <article className="review-item">
    <div className="review-heading">
      <strong>{review.author.fullName ?? 'Заказчик'}</strong>
      <span>Оценка: {review.rating} из 5</span>
      <time dateTime={review.createdAt}>{formatDateTime(review.createdAt)}</time>
    </div>
    <p>{review.comment}</p>
  </article>
}
