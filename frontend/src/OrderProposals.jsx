import { useState } from 'react'
import useOrderResource from './useOrderResource.js'

const money = new Intl.NumberFormat('ru-RU', { style: 'currency', currency: 'RUB', minimumFractionDigits: 0 })
const days = new Intl.NumberFormat('ru-RU', { style: 'unit', unit: 'day', unitDisplay: 'long' })
const availabilityMessages = {
  PROPOSAL_EXISTS: 'Ваш отклик отправлен.',
  VERIFICATION_REQUIRED: 'Чтобы откликнуться, нужно подтвердить квалификацию.',
  ORDER_CLOSED: 'Приём откликов завершён.',
}

export function ProposalForm({ token, orderId, availability }) {
  const [submitted, setSubmitted] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit(event) {
    event.preventDefault()
    if (busy || !token) {
      return
    }
    const form = event.currentTarget
    const coverLetter = form.elements.coverLetter.value.trim()
    if (coverLetter.length < 20) {
      form.elements.coverLetter.focus()
      setError('Опишите предложение хотя бы в 20 символах.')
      return
    }
    setBusy(true)
    setError('')
    try {
      const response = await fetch('/api/v1/orders/' + encodeURIComponent(orderId) + '/proposals', {
        method: 'POST',
        headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
        body: JSON.stringify({ coverLetter, price: Number(form.elements.price.value), durationDays: Number(form.elements.durationDays.value) }),
      })
      if (response.ok) {
        setSubmitted('PROPOSAL_EXISTS')
      } else {
        const problem = await response.json().catch(() => ({}))
        if (Object.hasOwn(availabilityMessages, problem.code)) {
          setSubmitted(problem.code)
        } else {
          setError(response.status === 400 ? 'Проверьте цену, срок и описание предложения.' : 'Не удалось отправить отклик. Повторите попытку.')
        }
      }
    } catch {
      setError('Не удалось подтвердить отправку. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <section className="registration-panel proposal-panel" aria-labelledby="proposal-heading">
    <h2 id="proposal-heading">Ваш отклик</h2>
    {(submitted || availability) !== 'AVAILABLE'
      ? <p role="status">{availabilityMessages[submitted || availability] || 'Сейчас откликнуться не удаётся. Обновите страницу.'}</p>
      : <form className="order-fields proposal-fields" onSubmit={submit}>
        <div className="registration-field"><label htmlFor="proposal-letter">Предложение</label>
          <textarea id="proposal-letter" name="coverLetter" rows="4" required minLength="20" aria-describedby="proposal-hint" />
          <small id="proposal-hint">Опишите, как выполните задание. Минимум 20 символов.</small>
        </div>
        <div className="registration-field proposal-term"><label htmlFor="proposal-price">Цена, ₽</label>
          <input id="proposal-price" name="price" type="number" min="0.01" max="999999999999.99" step="0.01" required />
        </div>
        <div className="registration-field proposal-term"><label htmlFor="proposal-duration">Срок, дней</label>
          <input id="proposal-duration" name="durationDays" type="number" min="1" max="32767" step="1" required />
        </div>
        {error && <p className="registration-error" role="alert">{error}</p>}
        <button type="submit" disabled={busy || !token}>{busy ? 'Отправляем…' : 'Отправить отклик'}</button>
      </form>}
  </section>
}

export function ProposalList({ orderId, token }) {
  const [attempt, setAttempt] = useState(0)
  const result = useOrderResource('/orders/' + encodeURIComponent(orderId) + '/proposals', token, attempt)

  return <section className="registration-panel proposal-panel" aria-labelledby="proposals-heading">
    <h2 id="proposals-heading">Отклики</h2>
    {result?.error ? <div role="alert">Не удалось загрузить отклики. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></div>
      : !result ? <p role="status">Загружаем отклики…</p>
      : result.data.length === 0 ? <p>Пока никто не откликнулся.</p>
      : result.data.map(proposal => <article key={proposal.id} className="proposal-item">
        <h3><a className="profile-link" href={'/executors/' + proposal.executor.userId}>{proposal.executor.displayName}</a></h3>
        <p>{proposal.coverLetter}</p>
        <ProposalTerms proposal={proposal} />
      </article>)}
  </section>
}

export function ProposalTerms({ proposal }) {
  return <dl><div><dt>Цена</dt><dd>{money.format(proposal.price)}</dd></div>
    <div><dt>Срок</dt><dd>{days.format(proposal.durationDays)}</dd></div></dl>
}
