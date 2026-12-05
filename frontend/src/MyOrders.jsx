import { useEffect, useRef, useState } from 'react'
import useOrderResource from './useOrderResource.js'
import OrderSelect from './OrderSelect.jsx'
import CancelOrderDialog from './CancelOrderDialog.jsx'

const statuses = {
  PUBLISHED: 'Опубликовано', IN_PROGRESS: 'В работе', COMPLETED: 'Завершено',
  CANCELLED: 'Отменено', BLOCKED: 'Заблокировано',
}
const money = new Intl.NumberFormat('ru-RU', { style: 'currency', currency: 'RUB', maximumFractionDigits: 2, minimumFractionDigits: 0 })
const date = new Intl.DateTimeFormat('ru-RU')

function orderBudget(order) {
  if (order.budgetMin == null) {
    return order.budgetMax == null ? 'Не указан' : 'до ' + money.format(order.budgetMax)
  }
  if (order.budgetMax == null) {
    return 'от ' + money.format(order.budgetMin)
  }
  return order.budgetMax === order.budgetMin ? money.format(order.budgetMin) : money.format(order.budgetMin) + ' – ' + money.format(order.budgetMax)
}

export default function MyOrders({ token, notice, refreshError, retryRefresh, savedNotice, consumeNotice }) {
  const [requestedPage, setPage] = useState(0)
  const [status, setStatus] = useState('')
  const [attempt, setAttempt] = useState(0)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [saved, setSaved] = useState(savedNotice)
  const [confirming, setConfirming] = useState(null)
  const trigger = useRef(null)
  const list = useRef(null)
  const focusOrder = useRef(savedNotice?.id)
  useEffect(() => {
    if (savedNotice) {
      consumeNotice()
    }
  }, [savedNotice, consumeNotice])
  const query = new URLSearchParams(saved ? { focusId: saved.id } : { page: requestedPage })
  if (status) {
    query.set('status', status)
  }
  const result = useOrderResource('/orders/my?' + query, token, attempt)
  const page = result?.data?.page ?? requestedPage
  useEffect(() => {
    if (result?.data && focusOrder.current) {
      const target = document.getElementById('order-title-' + focusOrder.current) ?? list.current
      target?.focus()
      focusOrder.current = null
    }
  }, [result])

  function showPage(number) {
    setSaved(null)
    focusOrder.current = null
    setPage(number)
  }

  async function cancel(order) {
    setConfirming(null)
    if (!token || busy) {
      return
    }
    setBusy(true)
    setMessage('')
    try {
      const response = await fetch('/api/v1/orders/' + order.id + '/cancel', { method: 'POST', headers: { Authorization: 'Bearer ' + token } })
      if (response.status === 409) {
        setMessage('Состояние задания изменилось. Список обновлён.')
      } else if (!response.ok) {
        throw new Error('Cancel failed')
      } else if (page > 0 && result.data.items.length === 1 && status === 'PUBLISHED') {
        showPage(page - 1)
      } else {
        showPage(page)
      }
    } catch {
      setMessage('Не удалось подтвердить снятие задания. Проверьте его статус в списке.')
    } finally {
      focusOrder.current = order.id
      setAttempt(n => n + 1)
      setBusy(false)
    }
  }

  return <main className="orders-main">
    <header className="orders-header">
      <h1>Мои задания</h1>
      <a className="order-edit" href="/orders/new"><span aria-hidden="true">+</span> Новое задание</a>
    </header>
    <div className="registration-field orders-filter"><label htmlFor="order-status" id="order-status-label">Статус</label>
        <OrderSelect id="order-status" value={status} disabled={busy}
          options={Object.entries({ '': 'Все статусы', ...statuses }).map(([value, label]) => ({ value, label }))}
          onChange={value => {
          setStatus(value)
          showPage(0)
        }} />
    </div>
    <section ref={list} tabIndex={-1} className="registration-panel" aria-label="Список заданий">
      {notice && <p role="alert">{notice}</p>}
      <div role="status" aria-atomic="true" id="orders-notice">{message && <p className="order-notice">{message}</p>}</div>
      {refreshError && <p role="alert">Не удалось обновить сеанс. <button type="button" onClick={retryRefresh}>Повторить</button></p>}
      {result?.error ? <div role="alert">Не удалось загрузить задания. <button type="button" onClick={() => setAttempt(n => n + 1)}>Повторить</button>
        {saved && <button type="button" className="account-logout" onClick={() => showPage(0)}>Показать все задания</button>}</div>
        : !result ? <p role="status">Загружаем задания…</p>
        : result.data.items.length === 0 ? <p>{status ? 'Заданий с таким статусом нет.' : 'У вас пока нет заданий.'}</p>
        : result.data.items.map(order => <article key={order.id} className="own-order">
          <div className="order-heading"><h2 tabIndex={-1} id={'order-title-' + order.id}
            aria-describedby={saved?.id === order.id ? 'saved-order-note' : undefined}>{order.title}</h2><span>{statuses[order.status] ?? order.status}</span></div>
          {saved?.id === order.id && <p className="saved-order-note" role="status" id="saved-order-note">{saved.text}</p>}
          <p>{order.description}</p>
          <dl><div><dt>Бюджет</dt><dd>{orderBudget(order)}</dd></div>
            <div><dt>Срок выполнения</dt><dd>{order.deadlineAt ? date.format(new Date(order.deadlineAt + 'T12:00:00')) : 'Не указан'}</dd></div></dl>
          {order.skills.length > 0 && <ul className="catalog-tags" aria-label="Навыки">{order.skills.map(skill => <li key={skill.id}>{skill.name}</li>)}</ul>}
          {(order.canEdit || order.canCancel) && <div className="order-actions">
            {order.canEdit && <a className="order-edit" href={'/orders/' + order.id + '/edit'}>Редактировать</a>}
            {order.canCancel && <button type="button" className="order-withdraw" disabled={busy || !token} onClick={event => {
              trigger.current = event.currentTarget
              setConfirming(order)
            }}>Снять с публикации</button>}
          </div>}
        </article>)}
      {result?.data?.totalPages > 1 && <nav aria-label="Страницы заданий" className="catalog-pager">
        <button type="button" className="account-logout" disabled={busy || page === 0} onClick={() => showPage(page - 1)}>Назад</button>
        <span>{page + 1} из {result.data.totalPages}</span>
        <button type="button" className="account-logout" disabled={busy || page + 1 >= result.data.totalPages} onClick={() => showPage(page + 1)}>Вперёд</button>
      </nav>}
    </section>
    {confirming && <CancelOrderDialog order={confirming} onConfirm={() => cancel(confirming)}
      onDismiss={() => {
        setConfirming(null)
        trigger.current?.focus()
      }} />}
  </main>
}
