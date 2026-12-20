import { useEffect, useRef, useState } from 'react'
import { percent, send } from './deals.js'
import SelectProposalDialog from './SelectProposalDialog.jsx'
import useCommissionPreview from './useCommissionPreview.js'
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
  const [price, setPrice] = useState('')
  const preview = useCommissionPreview(price, token, 300)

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
    {(submitted || availability) === 'VERIFICATION_REQUIRED' && <a className="profile-link" href="/verification">Пройти верификацию</a>}
    {(submitted || availability) !== 'AVAILABLE'
      ? <p role="status">{availabilityMessages[submitted || availability] || 'Сейчас откликнуться не удаётся. Обновите страницу.'}</p>
      : <form className="order-fields proposal-fields" onSubmit={submit}>
        <div className="registration-field"><label htmlFor="proposal-letter">Предложение</label>
          <textarea id="proposal-letter" name="coverLetter" rows="4" required minLength="20" aria-describedby="proposal-hint" />
          <small id="proposal-hint">Опишите, как выполните задание. Минимум 20 символов.</small>
        </div>
        <div className="registration-field proposal-term"><label htmlFor="proposal-price">Цена, ₽</label>
          <input id="proposal-price" name="price" type="number" min="0.01" max="999999999999.99" step="0.01" required
            aria-describedby="proposal-payout" onChange={event => setPrice(event.target.value)} />
        </div>
        <div className="registration-field proposal-term"><label htmlFor="proposal-duration">Срок, дней</label>
          <input id="proposal-duration" name="durationDays" type="number" min="1" max="32767" step="1" required />
        </div>
        <p id="proposal-payout" className="proposal-payout" aria-live="polite">{preview
          ? 'Комиссия платформы ' + percent.format(preview.ratePercent) + ' % — ' + money.format(preview.commissionAmount)
            + '. Вы получите примерно ' + money.format(preview.executorPayout) + '.'
          : 'Укажите цену, чтобы увидеть комиссию платформы и сумму к получению.'}</p>
        {error && <p className="registration-error" role="alert">{error}</p>}
        <button type="submit" disabled={busy || !token}>{busy ? 'Отправляем…' : 'Отправить отклик'}</button>
      </form>}
  </section>
}

const proposalStatuses = { PENDING: 'На рассмотрении', ACCEPTED: 'Выбран', REJECTED: 'Отклонён', WITHDRAWN: 'Отозван' }
const choiceProblems = {
  ORDER_CLOSED: 'Приём откликов уже завершён. Обновите страницу.',
  INVALID_STATE: 'Отклик уже обработан. Обновите страницу.',
}

export function ProposalList({ orderId, token, canChoose }) {
  const [attempt, setAttempt] = useState(0)
  const [statuses, setStatuses] = useState({})
  const [choosing, setChoosing] = useState(null)
  const [dealId, setDealId] = useState(null)
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  const trigger = useRef(null)
  const dealLink = useRef(null)
  const result = useOrderResource('/orders/' + encodeURIComponent(orderId) + '/proposals', token, attempt)

  useEffect(() => {
    if (dealId) {
      dealLink.current?.focus()
    }
  }, [dealId])

  function dismiss() {
    setChoosing(null)
    setError('')
    trigger.current?.focus()
  }

  async function choose() {
    if (busy) {
      return
    }
    setBusy(choosing.id)
    setError('')
    try {
      const response = await send(token, '/proposals/' + encodeURIComponent(choosing.id) + '/accept', 'POST')
      if (response.ok) {
        const next = {}
        for (const item of result.data) {
          const status = item.status ?? 'PENDING'
          next[item.id] = item.id === choosing.id ? 'ACCEPTED' : status === 'PENDING' ? 'REJECTED' : status
        }
        setStatuses(next)
        setDealId(response.data.id)
        setChoosing(null)
      } else {
        setError(choiceProblems[response.data.code] ?? 'Не удалось выбрать исполнителя. Повторите попытку.')
      }
    } catch {
      setError('Не удалось подтвердить выбор. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy('')
    }
  }

  async function reject(proposal) {
    if (busy) {
      return
    }
    setBusy(proposal.id)
    setError('')
    try {
      const response = await send(token, '/proposals/' + encodeURIComponent(proposal.id) + '/reject', 'POST')
      if (response.ok) {
        setStatuses(current => ({ ...current, [proposal.id]: 'REJECTED' }))
      } else {
        setError(response.status === 409 ? 'Отклик уже обработан. Обновите страницу.' : 'Не удалось отклонить отклик. Повторите попытку.')
      }
    } catch {
      setError('Не удалось отклонить отклик. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy('')
    }
  }

  return <section className="registration-panel proposal-panel" aria-labelledby="proposals-heading">
    <h2 id="proposals-heading">Отклики</h2>
    {dealId && <p className="order-notice" role="status">Исполнитель выбран, сделка создана.{' '}
      <a ref={dealLink} className="profile-link" href={'/deals/' + dealId}>Перейти к сделке</a></p>}
    {error && !choosing && <p className="registration-error" role="alert">{error}</p>}
    {result?.error ? <div role="alert">Не удалось загрузить отклики. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></div>
      : !result ? <p role="status">Загружаем отклики…</p>
      : result.data.length === 0 ? <p>Пока никто не откликнулся.</p>
      : result.data.map(proposal => {
        const status = statuses[proposal.id] ?? proposal.status ?? 'PENDING'
        return <article key={proposal.id} className="proposal-item">
          <div className="order-heading">
            <h3><a className="profile-link" href={'/executors/' + proposal.executor.userId}>{proposal.executor.displayName}</a></h3>
            {status !== 'PENDING' && <span>{proposalStatuses[status]}</span>}
          </div>
          <p>{proposal.coverLetter}</p>
          <ProposalTerms proposal={proposal} />
          {canChoose && !dealId && status === 'PENDING' && <div className="order-actions">
            <button type="button" disabled={Boolean(busy)} onClick={event => {
              trigger.current = event.currentTarget
              setError('')
              setChoosing(proposal)
            }}>Выбрать исполнителя</button>
            <button type="button" className="account-logout" disabled={Boolean(busy)}
              onClick={() => reject(proposal)}>{busy === proposal.id ? 'Отклоняем…' : 'Отклонить'}</button>
          </div>}
        </article>
      })}
    {choosing && <SelectProposalDialog proposal={choosing} token={token} busy={Boolean(busy)} error={error}
      onDismiss={dismiss} onConfirm={choose} />}
  </section>
}

export function ProposalTerms({ proposal }) {
  return <dl><div><dt>Цена</dt><dd>{money.format(proposal.price)}</dd></div>
    <div><dt>Срок</dt><dd>{days.format(proposal.durationDays)}</dd></div></dl>
}
