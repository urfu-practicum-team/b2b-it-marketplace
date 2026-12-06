import { useState } from 'react'
import OrderTerms from './OrderTerms.jsx'
import useOrderResource from './useOrderResource.js'

export default function OrderDetails({ orderId, token, refreshError, retryRefresh, notice }) {
  const [attempt, setAttempt] = useState(0)
  const result = useOrderResource('/orders/' + encodeURIComponent(orderId), token, attempt)
  const order = token && result?.data
  const missing = token && ['400', '404'].includes(result?.error)

  return <main className="registration-main order-details">
    <a className="profile-link" href="/orders">К списку заданий</a>
    {notice && <p role="alert">{notice}</p>}
    {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
      : missing ? <h1>Задание не найдено</h1>
      : token && result?.error ? <p role="alert">Не удалось загрузить задание. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
      : !order ? <p role="status">Загружаем задание…</p>
      : <article className="own-order">
        <h1>{order.title}</h1>
        <OrderTerms order={order} />
        <section><h2>Описание</h2><p>{order.description}</p></section>
        <section><h2>Условия приёмки</h2><p>{order.acceptanceCriteria || 'Не указаны'}</p></section>
      </article>}
  </main>
}
