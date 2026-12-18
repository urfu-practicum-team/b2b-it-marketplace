import { useState } from 'react'
import OrderTerms from './OrderTerms.jsx'
import useOrderResource from './useOrderResource.js'
import { ProposalForm, ProposalList } from './OrderProposals.jsx'
import { webAddress } from './webAddress.js'

export default function OrderDetails({ orderId, token, ownerView, refreshError, retryRefresh, notice }) {
  const [attempt, setAttempt] = useState(0)
  const result = useOrderResource((ownerView ? '/orders/my/' : '/orders/') + encodeURIComponent(orderId), token, attempt)
  const order = token && result?.data
  const missing = token && ['400', '403', '404'].includes(result?.error)
  const customerName = order?.customer?.companyName?.trim() || order?.customer?.fullName
  const website = webAddress(order?.customer?.companyWebsite || '')

  return <main className="registration-main order-details">
    <a className="profile-link" href={ownerView ? '/orders/my' : '/orders'}>{ownerView ? 'К моим заданиям' : 'К списку заданий'}</a>
    {notice && <p role="alert">{notice}</p>}
    {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
      : missing ? <h1>Задание не найдено</h1>
      : token && result?.error ? <p role="alert">Не удалось загрузить задание. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
      : !order ? <p role="status">Загружаем задание…</p>
      : <div className="order-proposals-layout"><article className="own-order">
        <h1>{order.title}</h1>
        {customerName && <section><h2>Заказчик</h2><p>{customerName}</p>
          {website && <a className="profile-link" href={website} target="_blank" rel="noopener noreferrer">Сайт компании</a>}
        </section>}
        <OrderTerms order={order} />
        <section><h2>Описание</h2><p>{order.description}</p></section>
        <section><h2>Условия приёмки</h2><p>{order.acceptanceCriteria || 'Не указаны'}</p></section>
      </article>
        {ownerView ? <ProposalList orderId={orderId} token={token} canChoose={order.status === 'PUBLISHED'} />
          : <ProposalForm orderId={orderId} token={token} availability={order.proposalAvailability} />}
      </div>}
  </main>
}
