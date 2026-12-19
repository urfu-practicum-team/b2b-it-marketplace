import { useState } from 'react'
import { send } from './deals.js'
import { ProposalTerms } from './OrderProposals.jsx'
import OrderSelect from './OrderSelect.jsx'
import useOrderResource from './useOrderResource.js'

const statuses = { PENDING: 'На рассмотрении', ACCEPTED: 'Принят', REJECTED: 'Отклонён', WITHDRAWN: 'Отозван' }
const filters = Object.entries({ '': 'Все статусы', ...statuses }).map(([value, label]) => ({ value, label }))

export default function MyProposals({ token, notice, refreshError, retryRefresh }) {
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState('')
  const [attempt, setAttempt] = useState(0)
  const [changed, setChanged] = useState({})
  const [busy, setBusy] = useState('')
  const [problem, setProblem] = useState('')
  const query = new URLSearchParams({ page })
  if (status) {
    query.set('status', status)
  }
  const result = useOrderResource('/proposals/my?' + query, token, attempt)
  const data = token && result?.data

  async function withdraw(proposal) {
    if (busy) {
      return
    }
    setBusy(proposal.id)
    setProblem('')
    try {
      const response = await send(token, '/proposals/' + encodeURIComponent(proposal.id) + '/withdraw', 'POST')
      if (response.ok) {
        setChanged(current => ({ ...current, [proposal.id]: 'WITHDRAWN' }))
      } else {
        setProblem(response.status === 409 ? 'Отклик уже обработан. Обновите страницу.' : 'Не удалось отозвать отклик. Повторите попытку.')
      }
    } catch {
      setProblem('Не удалось отозвать отклик. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy('')
    }
  }

  return <main className="orders-main">
    <header className="orders-header"><h1>Мои отклики</h1></header>
    <div className="registration-field orders-filter">
      <label id="proposal-status-label" htmlFor="proposal-status">Статус отклика</label>
      <OrderSelect id="proposal-status" options={filters} value={status} onChange={value => {
        setStatus(value)
        setPage(0)
      }} />
    </div>
    <section className="registration-panel" aria-label="Список откликов">
      {notice && <p role="alert">{notice}</p>}
      {problem && <p className="registration-error" role="alert">{problem}</p>}
      {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
        : result?.error ? <p role="alert">Не удалось загрузить отклики. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
        : !data ? <p role="status">Загружаем отклики…</p>
        : data.items.length === 0 ? <p>{status ? 'Откликов с таким статусом нет.' : 'У вас пока нет откликов.'}</p>
        : data.items.map(proposal => {
          const current = changed[proposal.id] ?? proposal.status
          return <article className="own-order" key={proposal.id}>
          <div className="order-heading"><h2>{proposal.orderStatus === 'PUBLISHED'
            ? <a href={'/orders/' + proposal.orderId} className="profile-link">{proposal.orderTitle}</a>
            : proposal.orderTitle}</h2><span>{statuses[current]}</span></div>
          {proposal.orderStatus !== 'PUBLISHED' && <p>Приём откликов завершён.</p>}
          <ProposalTerms proposal={proposal} />
          {current === 'PENDING' && <div className="order-actions">
            <button type="button" className="account-logout" disabled={Boolean(busy)}
              onClick={() => withdraw(proposal)}>{busy === proposal.id ? 'Отзываем…' : 'Отозвать отклик'}</button>
          </div>}
          {current === 'ACCEPTED' && <p><a className="profile-link" href="/deals">Перейти к сделкам</a></p>}
        </article>
        })}
      {data?.totalPages > 1 && <nav aria-label="Страницы откликов" className="catalog-pager">
        <button className="account-logout" disabled={page === 0} onClick={() => setPage(page - 1)}>Назад</button>
        <span>{page + 1} из {data.totalPages}</span>
        <button className="account-logout" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Вперёд</button>
      </nav>}
    </section>
  </main>
}
