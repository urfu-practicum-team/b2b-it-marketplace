import { useState } from 'react'
import { formatDateTime } from './deals.js'
import { DisputeDeadline, executionLabels, resolutions } from './DisputeDecision.jsx'
import OrderSelect from './OrderSelect.jsx'
import useOrderResource from './useOrderResource.js'

const filters = [{ value: 'OPEN', label: 'Открытые' }, { value: 'RESOLVED', label: 'С решением' }]

export default function DisputeQueue({ token, notice, refreshError, retryRefresh }) {
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState('OPEN')
  const [attempt, setAttempt] = useState(0)
  const result = useOrderResource('/admin/disputes?' + new URLSearchParams({ status, page, size: 20 }), token, attempt)
  const data = token && result?.data

  return <main className="orders-main">
    <header className="orders-header"><h1>Споры</h1></header>
    <div className="registration-field orders-filter">
      <label id="dispute-status-label" htmlFor="dispute-status">Статус спора</label>
      <OrderSelect id="dispute-status" value={status} options={filters} onChange={value => {
        setStatus(value)
        setPage(0)
      }} />
    </div>
    <section className="registration-panel" aria-label="Список споров">
      {notice && <p role="alert">{notice}</p>}
      {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
        : result?.error ? <p role="alert">Не удалось загрузить споры. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
        : !data ? <p role="status">Загружаем споры…</p>
        : !data.items.length ? <p>Споров с таким статусом нет.</p>
        : data.items.map(item => <article className="own-order" key={item.id}>
          <div className="order-heading">
            <h2><a className="profile-link" href={'/deals/' + item.dealId}>Спор от {formatDateTime(item.openedAt)}</a></h2>
            <DisputeDeadline dispute={item} />
          </div>
          <div>{item.reason.length > 200 ? item.reason.slice(0, 200) + '…' : item.reason}</div>
          {item.resolution && <div>{resolutions[item.resolution]} · {executionLabels[item.executionStatus]}</div>}
        </article>)}
      {data && (page > 0 || data.totalPages > 1) && <nav aria-label="Страницы споров" className="catalog-pager">
        <button className="account-logout" disabled={page === 0} onClick={() => setPage(page - 1)}>Назад</button>
        <span>{page + 1} из {data.totalPages}</span>
        <button className="account-logout" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Вперёд</button>
      </nav>}
    </section>
  </main>
}
