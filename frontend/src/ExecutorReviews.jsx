import { useState } from 'react'
import ReviewCard from './ReviewCard.jsx'
import useOrderResource from './useOrderResource.js'

export default function ExecutorReviews({ executorId, token }) {
  const [page, setPage] = useState(0)
  const [attempt, setAttempt] = useState(0)
  const reviews = useOrderResource('/users/' + encodeURIComponent(executorId) + '/reviews?page=' + page, token, attempt)
  const data = reviews?.data

  return <section className="executor-reviews" aria-labelledby="reviews-heading">
    <h2 id="reviews-heading">Отзывы</h2>
    {reviews?.error ? <p role="alert">Не удалось загрузить отзывы. <button type="button" onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
      : !data ? <p role="status">Загружаем отзывы…</p>
      : data.items.length === 0 ? <p>Отзывов пока нет.</p>
      : data.items.map(review => <ReviewCard key={review.id} review={review} />)}
    {data?.totalPages > 1 && <nav aria-label="Страницы отзывов" className="catalog-pager">
      <button type="button" className="account-logout" disabled={page === 0} onClick={() => setPage(page - 1)}>Назад</button>
      <span>{page + 1} из {data.totalPages}</span>
      <button type="button" className="account-logout" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Вперёд</button>
    </nav>}
  </section>
}
