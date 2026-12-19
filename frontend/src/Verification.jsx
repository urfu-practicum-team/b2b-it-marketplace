import { useEffect, useState } from 'react'
import { Download } from './Portfolio.jsx'
import OrderSelect from './OrderSelect.jsx'
import VerificationForm from './VerificationForm.jsx'
import VerificationReview from './VerificationReview.jsx'
import './verification.css'

const queue = '/admin/verification-requests'
const statusNames = { PENDING: 'На проверке', APPROVED: 'Проверен', REJECTED: 'Отклонён' }
const filters = Object.entries(statusNames).map(([value, label]) => ({ value, label }))
const dateTime = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'medium' })

function RequestTime({ request }) {
  const [now, setNow] = useState(Date.now)
  const { submittedAt, reviewedAt } = request
  useEffect(() => {
    if (!reviewedAt) {
      const timer = setInterval(() => setNow(Date.now()), 1000)
      return () => clearInterval(timer)
    }
  }, [reviewedAt])
  const elapsed = Math.max(0, (reviewedAt ? Date.parse(reviewedAt) : now) - Date.parse(submittedAt))
  const duration = Math.floor(elapsed / 60000) + ':' + String(Math.floor(elapsed / 1000) % 60).padStart(2, '0')
  const late = elapsed > 300000
  return <div className="verification-time">
    <p>Отправлено {dateTime.format(new Date(submittedAt))}</p>
    {reviewedAt && <p>Решение принято {dateTime.format(new Date(reviewedAt))}</p>}
    <strong className={late ? 'late' : !reviewedAt && elapsed >= 240000 ? 'urgent' : undefined}>
      {reviewedAt ? 'Время проверки' : 'Ожидание'} {duration}{late ? ' · Срок превышен' : ''}
    </strong>
  </div>
}

function useRequests(path, token, poll) {
  const [result, setResult] = useState(null)
  const [attempt, setAttempt] = useState(0)
  const current = result?.path === path ? result : null
  const data = current?.data
  const refresh = poll || data?.[0]?.status === 'PENDING'
  useEffect(() => {
    if (token && refresh && current) {
      const timer = setTimeout(() => setAttempt(n => n + 1), 5000)
      return () => clearTimeout(timer)
    }
  }, [token, refresh, current])

  useEffect(() => {
    if (!token) {
      return
    }
    const controller = new AbortController()
    async function read() {
      try {
        const response = await fetch('/api/v1' + path, { headers: { Authorization: 'Bearer ' + token }, signal: controller.signal })
        if (!response.ok) {
          throw new Error()
        }
        const data = await response.json()
        if (!controller.signal.aborted) {
          setResult({ path, data })
        }
      } catch {
        if (!controller.signal.aborted) {
          setResult(previous => ({ path, data: previous?.path === path ? previous.data : null, error: true }))
        }
      }
    }
    read()
    return () => controller.abort()
  }, [path, token, attempt])
  return {
    data, error: current?.error,
    retry: () => setAttempt(n => n + 1),
    update: data => setResult({ path, data }),
  }
}

function RequestQueue({ data, page, setPage }) {
  return <>
    {!data.items.length && <p>Заявок с этим статусом нет.</p>}
    {data.items.map(request => <article key={request.id} className="verification-entry">
      <h2>{request.executor.fullName}</h2>
      <RequestTime request={request} />
      <a className="profile-link" href={queue + '/' + request.id}>
        {request.status === 'PENDING' ? 'Рассмотреть заявку' : 'Посмотреть решение'}
      </a>
    </article>)}
    {(page > 0 || data.totalPages > 1) && <nav aria-label="Страницы заявок" className="profile-actions">
      <button className="account-logout" disabled={page === 0} onClick={() => setPage(page - 1)}>Назад</button>
      <span>Страница {page + 1}</span>
      <button className="account-logout" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Далее</button>
    </nav>}
  </>
}

function RequestSummary({ request, token }) {
  return <article className="verification-entry">
    <h2>{statusNames[request.status]}</h2>
    <RequestTime request={request} />
    {request.rejectReason && <p>Причина отказа — {request.rejectReason}</p>}
    <details>
      <summary>Документы заявки</summary>
      <p>Паспорт</p>
      <Download file={request.passportFile} token={token} />
      <p>ИНН {request.inn}</p>
      {request.innFile && <Download file={request.innFile} token={token} />}
    </details>
  </article>
}

function MyRequests({ data, token, update, user }) {
  const [latest, ...history] = data
  return <>
    <div aria-live="polite">
      {latest && <RequestSummary request={latest} token={token} />}
      {latest?.status === 'APPROVED' && <a className="profile-link" href="/orders">Перейти к заданиям</a>}
      {latest?.status === 'PENDING' && <p>Результат появится здесь автоматически.</p>}
    </div>
    {(!latest || latest.status === 'REJECTED') && <VerificationForm token={token} user={user}
      onSent={request => update([request, ...data])} />}
    {!!history.length && <details>
      <summary>Предыдущие заявки ({history.length})</summary>
      {history.map(request => <RequestSummary request={request} token={token} key={request.id} />)}
    </details>}
  </>
}

export default function Verification({ user, requestId, token, refreshError, retryRefresh, notice }) {
  const admin = user.role === 'ADMIN'
  const [status, setStatus] = useState('PENDING')
  const [page, setPage] = useState(0)
  const path = !admin ? '/verification-requests/me' : requestId ? queue + '/' + encodeURIComponent(requestId)
    : queue + '?status=' + status + '&page=' + page + '&size=20'
  const { data, error, retry, update } = useRequests(path, token, admin && !requestId && status === 'PENDING')

  return <main className="registration-main verification">
    <header className="registration-fields">
      <h1>{!admin ? 'Верификация' : requestId ? 'Проверка заявки' : 'Верификация исполнителей'}</h1>
      {!admin ? <>
        <p>Пройдите проверку, чтобы откликаться на задания. Администратор сверит документы и оценит работы из вашего портфолио.</p>
        <p>Срок проверки — до пяти минут с момента отправки заявки.</p>
        <a className="profile-link" href="/profile">Мой профиль</a>
      </> : requestId ? <>
        <a className="profile-link" href={queue}>К списку заявок</a>
        {data && <RequestTime request={data} />}
      </> : <>
        <p>Сначала показаны заявки, которые ждут дольше всего. Срок проверки — пять минут.</p>
        <div className="registration-field">
          <label htmlFor="verification-filter" id="verification-filter-label">Статус</label>
          <OrderSelect id="verification-filter" options={filters} value={status} onChange={value => {
            setStatus(value)
            setPage(0)
          }} />
        </div>
      </>}
    </header>
    <section className="registration-panel registration-fields">
      {notice && <p role="alert">{notice}</p>}
      {refreshError && <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>}
      {error && <p role="alert">Не удалось обновить данные. <button onClick={retry}>Повторить</button></p>}
      {!data && !error && !refreshError && <p role="status">Загружаем данные…</p>}
      {data && (!admin ? <MyRequests data={data} token={token} user={user} update={update} />
        : requestId ? <VerificationReview request={data} token={token} onDecision={update} />
        : <RequestQueue data={data} page={page} setPage={setPage} />)}
    </section>
  </main>
}
