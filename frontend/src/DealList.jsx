import { useState } from 'react'
import { dealStatuses, formatDate, money } from './deals.js'
import './deals.css'
import OrderSelect from './OrderSelect.jsx'
import useOrderResource from './useOrderResource.js'

const filters = Object.entries({ '': 'Все статусы', ...dealStatuses }).map(([value, label]) => ({ value, label }))

export default function DealList({ token, role, notice, refreshError, retryRefresh }) {
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState('')
  const [attempt, setAttempt] = useState(0)
  const query = new URLSearchParams({ page })
  if (status) {
    query.set('status', status)
  }
  const result = useOrderResource('/deals?' + query, token, attempt)
  const data = token && result?.data
  const customerView = role === 'CUSTOMER'

  return <main className="orders-main">
    <header className="orders-header"><h1>Сделки</h1></header>
    <div className="registration-field orders-filter">
      <label id="deal-status-label" htmlFor="deal-status">Статус сделки</label>
      <OrderSelect id="deal-status" options={filters} value={status} onChange={value => {
        setStatus(value)
        setPage(0)
      }} />
    </div>
    <section className="registration-panel" aria-label="Список сделок">
      {notice && <p role="alert">{notice}</p>}
      {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
        : result?.error ? <p role="alert">Не удалось загрузить сделки. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
        : !data ? <p role="status">Загружаем сделки…</p>
        : data.items.length === 0 ? <p>{status ? 'Сделок с таким статусом нет.'
          : customerView ? 'Сделок пока нет. Они появятся, когда вы выберете исполнителя.' : 'Сделок пока нет. Они появятся, когда заказчик выберет ваш отклик.'}</p>
        : data.items.map(deal => <article className="own-order" key={deal.id}>
          <div className="order-heading">
            <h2><a className="profile-link" href={'/deals/' + deal.id}>{deal.orderTitle}</a></h2>
            <span>{dealStatuses[deal.status]}</span>
          </div>
          <dl>
            <div><dt>{customerView ? 'Исполнитель' : 'Заказчик'}</dt><dd>{(customerView ? deal.executor : deal.customer).name ?? '—'}</dd></div>
            <div><dt>Сумма</dt><dd>{money.format(deal.amount)}</dd></div>
            {!customerView && <div><dt>К выплате</dt><dd>{money.format(deal.executorPayout)}</dd></div>}
            {deal.deadlineAt && <div><dt>Срок</dt><dd>{formatDate(deal.deadlineAt)}</dd></div>}
          </dl>
        </article>)}
      {data?.totalPages > 1 && <nav aria-label="Страницы сделок" className="catalog-pager">
        <button className="account-logout" disabled={page === 0} onClick={() => setPage(page - 1)}>Назад</button>
        <span>{page + 1} из {data.totalPages}</span>
        <button className="account-logout" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Вперёд</button>
      </nav>}
    </section>
  </main>
}
