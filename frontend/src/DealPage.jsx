import { useCallback, useState } from 'react'
import { dealHints, dealStatuses, formatDate, formatDateTime, money, percent, send, submissionStatuses } from './deals.js'
import './deals.css'
import ConfirmDialog from './ConfirmDialog.jsx'
import DealPayments from './DealPayments.jsx'
import DealReview from './DealReview.jsx'
import { Download } from './Portfolio.jsx'
import DealNda from './DealNda.jsx'
import RevisionDialog from './RevisionDialog.jsx'
import SubmitResult from './SubmitResult.jsx'
import useOrderResource from './useOrderResource.js'

export default function DealPage({ dealId, token, role, notice, refreshError, retryRefresh }) {
  const [attempt, setAttempt] = useState(0)
  const [revising, setRevising] = useState(false)
  const [accepting, setAccepting] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const path = '/deals/' + encodeURIComponent(dealId)
  const deal = useOrderResource(path, token, attempt)
  const submissions = useOrderResource(path + '/submissions', token, attempt)
  const data = token && deal?.data
  const refresh = useCallback(() => setAttempt(n => n + 1), [])

  async function requestRevision(comment) {
    if (busy) {
      return
    }
    setBusy(true)
    setError('')
    try {
      const response = await send(token, path + '/request-revision', 'POST', { comment })
      if (response.ok) {
        setRevising(false)
        refresh()
      } else {
        setError(response.status === 409 ? 'Статус сделки изменился. Обновите страницу.'
          : 'Не удалось вернуть результат на доработку. Повторите попытку.')
      }
    } catch {
      setError('Не удалось отправить запрос. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  async function accept() {
    if (busy) {
      return
    }
    setBusy(true)
    setError('')
    try {
      const response = await send(token, path + '/accept', 'POST')
      if (response.ok) {
        setAccepting(false)
        refresh()
      } else {
        setError(response.status === 409 ? 'Статус сделки изменился. Обновите страницу.'
          : 'Не удалось принять результат. Повторите попытку.')
      }
    } catch {
      setError('Не удалось отправить запрос. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <main className="orders-main deal-page">
    {role === 'ADMIN' ? <a className="profile-link" href="/admin/disputes">К списку споров</a>
      : <a className="profile-link" href="/deals">К списку сделок</a>}
    {notice && <p role="alert">{notice}</p>}
    {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
      : deal?.error === '404' || deal?.error === '403' ? <p role="alert">Сделка не найдена или недоступна.</p>
      : deal?.error ? <p role="alert">Не удалось загрузить сделку. <button onClick={refresh}>Повторить</button></p>
      : !data ? <p role="status">Загружаем сделку…</p>
      : <>
        <article className="registration-panel own-order">
          <div className="order-heading"><h1>{data.orderTitle}</h1><span>{dealStatuses[data.status]}</span></div>
          {!data.dispute && dealHints[data.status] && <p className="deal-hint">{dealHints[data.status]}</p>}
          <dl className="deal-terms">
            <div><dt>Заказчик</dt><dd>{data.customer.name ?? '—'}</dd></div>
            <div><dt>Исполнитель</dt><dd><a className="profile-link" href={'/executors/' + data.executor.id}>{data.executor.name ?? '—'}</a></dd></div>
            <div><dt>Сумма сделки</dt><dd>{money.format(data.amount)}</dd></div>
            <div><dt>Комиссия платформы</dt><dd>{percent.format(data.commissionRate)} % ({money.format(data.commissionAmount)})</dd></div>
            <div><dt>Исполнитель получит</dt><dd>{money.format(data.executorPayout)}</dd></div>
            {data.deadlineAt && <div><dt>Срок</dt><dd>{formatDate(data.deadlineAt)}</dd></div>}
          </dl>
          {(role === 'CUSTOMER' || role === 'EXECUTOR') && <DealNda key={path} path={path + '/nda'} token={token} role={role} required={data.ndaRequired} />}
          {role === 'CUSTOMER' && data.status === 'IN_REVIEW' && !data.cancelAgreedAt && <div className="deal-actions">
            <button type="button" onClick={() => {
              setError('')
              setAccepting(true)
            }}>Принять результат</button>
            <button type="button" className="order-keep" onClick={() => {
              setError('')
              setRevising(true)
            }}>Запросить доработку</button>
          </div>}
        </article>
        <DealPayments deal={data} token={token} role={role} attempt={attempt} onChanged={refresh} />
        {role !== 'ADMIN' && data.status === 'COMPLETED' && <DealReview dealId={dealId} token={token} role={role} />}
        <section className="registration-panel proposal-panel deal-agreement" aria-labelledby="agreement-heading">
          <h2 id="agreement-heading">Условия сделки</h2>
          <p className="deal-hint">Зафиксированы при выборе исполнителя. По ним сдаётся и принимается результат.</p>
          <div><h3>Описание задания</h3><p>{data.description}</p></div>
          <div><h3>Условия приёмки</h3><p>{data.acceptanceCriteria || 'Не указаны'}</p></div>
        </section>
        {role === 'EXECUTOR' && data.status === 'IN_PROGRESS' && !data.cancelAgreedAt && <SubmitResult dealId={dealId} token={token} onSubmitted={refresh} />}
        <section className="registration-panel proposal-panel" aria-labelledby="submissions-heading">
          <h2 id="submissions-heading">Сданный результат</h2>
          {submissions?.error ? <p role="alert">Не удалось загрузить результат. <button onClick={refresh}>Повторить</button></p>
            : !submissions ? <p role="status">Загружаем результат…</p>
            : submissions.data.length === 0 ? <p>Результат ещё не сдан.</p>
            : submissions.data.map(item => <article key={item.id} className="submission-item">
              <div className="order-heading">
                <h3>Сдача от {formatDateTime(item.submittedAt)}</h3>
                <span>{submissionStatuses[item.status]}</span>
              </div>
              {item.comment && <p>{item.comment}</p>}
              {/^https?:\/\//i.test(item.resultUrl ?? '') && <p>Ссылка на результат: <a className="profile-link" href={item.resultUrl}
                target="_blank" rel="noopener noreferrer">{item.resultUrl}</a></p>}
              {item.files.map(file => <Download key={file.id} file={file} token={token} />)}
              {item.revisionComment && <p className="submission-revision">Комментарий заказчика: {item.revisionComment}</p>}
            </article>)}
        </section>
      </>}
    {accepting && data && <ConfirmDialog id="accept-result" heading="Принять результат?" keepLabel="Не принимать"
      confirmLabel="Принять и выплатить" busy={busy} error={error} onDismiss={() => setAccepting(false)} onConfirm={accept}>
      Сделка будет считаться выполненной, исполнителю будет выплачено {money.format(data.executorPayout)}. Вернуть результат
      на доработку после этого нельзя.
    </ConfirmDialog>}
    {revising && <RevisionDialog busy={busy} error={error} onDismiss={() => setRevising(false)} onConfirm={requestRevision} />}
  </main>
}
