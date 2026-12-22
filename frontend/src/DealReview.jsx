import { useState } from 'react'
import { send } from './deals.js'
import OrderSelect from './OrderSelect.jsx'
import ReviewCard from './ReviewCard.jsx'
import useOrderResource from './useOrderResource.js'

const ratings = [
  { value: '5', label: '5 — отлично' },
  { value: '4', label: '4 — хорошо' },
  { value: '3', label: '3 — нормально' },
  { value: '2', label: '2 — плохо' },
  { value: '1', label: '1 — очень плохо' },
]

export default function DealReview({ dealId, token, role }) {
  const path = '/deals/' + encodeURIComponent(dealId) + '/reviews'
  const [attempt, setAttempt] = useState(0)
  const [rating, setRating] = useState('')
  const [comment, setComment] = useState('')
  const [errors, setErrors] = useState({})
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const reviews = useOrderResource(path, token, attempt)
  const reload = () => setAttempt(n => n + 1)

  async function submit(event) {
    event.preventDefault()
    if (busy || !token) {
      return
    }
    const text = comment.trim()
    const invalid = {}
    if (!rating) {
      invalid.rating = 'Выберите оценку.'
    }
    if (!text) {
      invalid.comment = 'Напишите текст отзыва.'
    }
    setErrors(invalid)
    setError('')
    if (invalid.rating || invalid.comment) {
      document.getElementById(invalid.rating ? 'review-rating' : 'review-comment').focus()
      return
    }
    setBusy(true)
    try {
      const response = await send(token, path, 'POST', { rating: Number(rating), comment: text })
      if (response.ok || response.data?.code === 'REVIEW_EXISTS') {
        reload()
      } else {
        setError(response.status === 409 ? 'Статус сделки изменился. Обновите страницу.'
          : response.status === 400 ? 'Проверьте оценку и текст отзыва.' : 'Не удалось опубликовать отзыв. Повторите попытку.')
      }
    } catch {
      setError('Не удалось отправить отзыв. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <section className="registration-panel proposal-panel" aria-labelledby="deal-review-heading">
    <h2 id="deal-review-heading">Отзыв об исполнителе</h2>
    {reviews?.error ? <p role="alert">Не удалось загрузить отзыв. <button type="button" onClick={reload}>Повторить</button></p>
      : !reviews ? <p role="status">Загружаем отзыв…</p>
      : reviews.data.length > 0 ? reviews.data.map(review => <ReviewCard key={review.id} review={review} />)
      : role !== 'CUSTOMER' ? <p>Заказчик ещё не оставил отзыв.</p>
      : <form className="order-fields" onSubmit={submit} noValidate>
        <div className="registration-field">
          <label htmlFor="review-rating" id="review-rating-label">Оценка</label>
          <OrderSelect id="review-rating" value={rating} options={ratings} onChange={setRating} placeholder="Выберите оценку"
            required disabled={busy} error={errors.rating} />
          {errors.rating && <span id="review-rating-error" className="registration-error">{errors.rating}</span>}
        </div>
        <div className="registration-field">
          <label htmlFor="review-comment">Текст отзыва</label>
          <textarea id="review-comment" rows="3" maxLength="2000" required value={comment} aria-invalid={Boolean(errors.comment)}
            aria-describedby={errors.comment ? 'review-comment-error' : 'review-comment-hint'} onChange={event => setComment(event.target.value)} />
          <small id="review-comment-hint">Отзыв появится в профиле исполнителя. Изменить его после публикации нельзя.</small>
          {errors.comment && <span id="review-comment-error" className="registration-error">{errors.comment}</span>}
        </div>
        {error && <p className="registration-error" role="alert">{error}</p>}
        <button type="submit" disabled={busy || !token}>{busy ? 'Отправляем…' : 'Опубликовать отзыв'}</button>
      </form>}
  </section>
}
