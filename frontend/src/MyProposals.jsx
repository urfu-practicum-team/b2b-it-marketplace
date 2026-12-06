import { useState } from 'react'
import { ProposalTerms } from './OrderProposals.jsx'
import OrderSelect from './OrderSelect.jsx'
import useOrderResource from './useOrderResource.js'

const statuses = { PENDING: 'На рассмотрении', ACCEPTED: 'Принят', REJECTED: 'Отклонён', WITHDRAWN: 'Отозван' }
const filters = Object.entries({ '': 'Все статусы', ...statuses }).map(([value, label]) => ({ value, label }))

export default function MyProposals({ token, notice, refreshError, retryRefresh }) {
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState('')
  const [attempt, setAttempt] = useState(0)
  const query = new URLSearchParams({ page })
  if (status) {
    query.set('status', status)
  }
  const result = useOrderResource('/proposals/my?' + query, token, attempt)
  const data = token && result?.data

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
      {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
        : result?.error ? <p role="alert">Не удалось загрузить отклики. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
        : !data ? <p role="status">Загружаем отклики…</p>
        : data.items.length === 0 ? <p>{status ? 'Откликов с таким статусом нет.' : 'У вас пока нет откликов.'}</p>
        : data.items.map(proposal => <article className="own-order" key={proposal.id}>
          <div className="order-heading"><h2>{proposal.orderStatus === 'PUBLISHED'
            ? <a href={'/orders/' + proposal.orderId} className="profile-link">{proposal.orderTitle}</a>
            : proposal.orderTitle}</h2><span>{statuses[proposal.status]}</span></div>
          {proposal.orderStatus !== 'PUBLISHED' && <p>Приём откликов завершён.</p>}
          <ProposalTerms proposal={proposal} />
        </article>)}
      {data?.totalPages > 1 && <nav aria-label="Страницы откликов" className="catalog-pager">
        <button className="account-logout" disabled={page === 0} onClick={() => setPage(page - 1)}>Назад</button>
        <span>{page + 1} из {data.totalPages}</span>
        <button className="account-logout" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Вперёд</button>
      </nav>}
    </section>
  </main>
}
