import { useEffect, useRef, useState } from 'react'
import ConfirmDialog from './ConfirmDialog.jsx'
import DealDispute from './DealDispute.jsx'
import { failureText, formatDateTime, money, paymentStatuses, paymentTypes, send } from './deals.js'
import useOrderResource from './useOrderResource.js'

const otherParty = { CUSTOMER: 'исполнитель', EXECUTOR: 'заказчик' }
const requester = { CUSTOMER: 'Заказчик', EXECUTOR: 'Исполнитель' }
const closed = ['COMPLETED', 'CANCELLED', 'REFUNDED']

function errorText({ status, data }) {
  if (status === 502) {
    return 'Платёжная система не ответила. Повторите попытку позже.'
  }
  if (data?.code === 'PAYMENT_IN_PROGRESS') {
    return 'Оплата ещё выполняется. Дождитесь её завершения и повторите отмену.'
  }
  if (data?.code === 'PAYOUT_ACCOUNT_MISSING') {
    return 'Исполнитель ещё не указал кошелёк для выплаты.'
  }
  if (status === 400) {
    return 'Укажите номер кошелька ЮMoney: от 11 до 20 цифр.'
  }
  return status === 409 ? 'Статус сделки изменился. Обновите страницу.' : 'Не удалось выполнить действие. Повторите попытку.'
}

function summary(deal, deposit) {
  if (deal.status !== 'PENDING_FUNDING') {
    return deposit?.status === 'SUCCEEDED' ? 'Оплата зарезервирована: ' + money.format(deposit.amount) + '.' : null
  }
  if (deposit?.status === 'PENDING') {
    return 'Оплата ожидает подтверждения платёжной системы.'
  }
  if (deposit?.status === 'CANCELED') {
    return 'Оплата не прошла: ' + failureText(deposit.failureReason) + '. Попробуйте ещё раз.'
  }
  return 'Оплата ещё не зарезервирована. Исполнитель приступит к работе после резервирования.'
}

export default function DealPayments({ deal, token, role, attempt, onChanged }) {
  const path = '/deals/' + encodeURIComponent(deal.id)
  const payments = useOrderResource(path + '/payments', token, attempt)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [confirm, setConfirm] = useState(null)
  const [walletError, setWalletError] = useState('')
  const returned = useRef(new URLSearchParams(window.location.search).get('payment') === 'return')
  const wallet = useRef(null)

  useEffect(() => {
    if (!returned.current || !token) {
      return
    }
    returned.current = false
    window.history.replaceState(null, '', window.location.pathname)
    send(token, path + '/payments/sync', 'POST').catch(() => {}).finally(onChanged)
  }, [token, path, onChanged])

  const list = payments?.data ?? []
  const latest = type => list.find(item => item.type === type)
  const deposit = latest('DEPOSIT')
  const payout = latest('PAYOUT')
  const refund = latest('REFUND')
  const party = role === 'CUSTOMER' || role === 'EXECUTOR'
  const funded = deal.status === 'IN_PROGRESS' || deal.status === 'IN_REVIEW'
  const payoutLive = payout && payout.status !== 'CANCELED'
  const canDispute = !deal.cancelAgreedAt
    && (funded || (deal.status === 'ACCEPTED' && payments?.data && !payoutLive))
  const note = !deal.dispute && summary(deal, deposit)

  async function act(suffix, method, body, onDone = onChanged) {
    if (busy) {
      return
    }
    setBusy(true)
    setError('')
    try {
      const response = await send(token, path + suffix, method, body)
      if (response.ok) {
        setConfirm(null)
        onDone(response.data)
      } else {
        setError(errorText(response))
      }
    } catch {
      setError('Не удалось отправить запрос. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  function reserve() {
    act('/payments/deposit', 'POST', undefined, data => {
      if (data.confirmationUrl) {
        window.location.assign(data.confirmationUrl)
      } else {
        onChanged()
      }
    })
  }

  function saveWallet(event) {
    event.preventDefault()
    const account = wallet.current.value.replace(/\s/g, '')
    if (!/^\d{11,20}$/.test(account)) {
      setWalletError('Укажите номер кошелька ЮMoney: от 11 до 20 цифр.')
      wallet.current.focus()
      return
    }
    setWalletError('')
    act('/payout-account', 'PUT', { account }, () => {
      wallet.current.value = ''
      onChanged()
    })
  }

  const dialogs = {
    unpaid: { heading: 'Отменить сделку?', keep: 'Не отменять', confirm: 'Отменить сделку',
      text: 'Оплата не резервировалась, поэтому деньги не списываются. Задание получит статус «Отменено».' },
    propose: { heading: 'Предложить отмену сделки?', keep: 'Не предлагать', confirm: 'Предложить отмену',
      text: 'Сделка отменится, когда ' + otherParty[role] + ' подтвердит отмену. Заказчику вернётся вся сумма — '
        + money.format(deal.amount) + ', комиссия платформы не удерживается.' },
    agree: { heading: 'Подтвердить отмену сделки?', keep: 'Не подтверждать', confirm: 'Подтвердить отмену',
      text: 'Заказчику вернётся вся сумма — ' + money.format(deal.amount) + '. Сдать или принять результат по сделке будет нельзя.' },
  }
  const dialog = confirm && dialogs[confirm]

  return <section className="registration-panel proposal-panel" aria-labelledby="payments-heading">
    <h2 id="payments-heading">Расчёты</h2>
    {note && <p className="deal-hint">{note}</p>}
    {payments?.error ? <p>Не удалось загрузить операции. <button type="button" onClick={onChanged}>Повторить</button></p>
      : list.length > 0 && <ul className="payment-list">
        {list.map(item => <li key={item.id} className="payment-item">
          <span>{paymentTypes[item.type]}</span>
          <span>{money.format(item.amount)}</span>
          <span>{paymentStatuses[item.type][item.status]}{item.status === 'CANCELED' && ': ' + failureText(item.failureReason)}</span>
          <time dateTime={item.completedAt ?? item.createdAt}>{formatDateTime(item.completedAt ?? item.createdAt)}</time>
        </li>)}
      </ul>}

    {deal.status === 'ACCEPTED' && !deal.payoutAccount && role === 'CUSTOMER'
      && <p className="deal-hint">Исполнитель ещё не указал кошелёк для выплаты. Выплата начнётся автоматически, когда он это сделает.</p>}
    {deal.status === 'ACCEPTED' && payout?.status === 'PENDING'
      && <p className="deal-hint">Выплата уже отправлена. Пока платёжная система её обрабатывает, открыть спор нельзя.</p>}

    {funded && deal.cancelAgreedAt
      && <p className="deal-hint">Стороны согласовали отмену. Заказчику возвращается вся сумма — {money.format(deal.amount)}.</p>}
    {funded && deal.cancelRequestedBy && !deal.cancelAgreedAt && <p className="deal-hint">
      {deal.cancelRequestedBy === role ? 'Вы предложили отменить сделку. Ждём подтверждения: ' + otherParty[role] + ' должен согласиться.'
        : requester[deal.cancelRequestedBy] + ' предлагает отменить сделку с полным возвратом оплаты.'}
    </p>}

    {role === 'EXECUTOR' && !closed.includes(deal.status) && !payoutLive
      && deal.dispute?.resolution !== 'REFUND_TO_CUSTOMER'
      && <form className="order-fields" onSubmit={saveWallet} noValidate>
        <div className="registration-field">
          <label htmlFor="payout-account">Кошелёк ЮMoney для выплаты</label>
          <input id="payout-account" ref={wallet} inputMode="numeric" autoComplete="off" maxLength="24"
            aria-invalid={walletError ? true : undefined} aria-describedby="payout-account-hint" />
          <small id="payout-account-hint">{deal.payoutAccount ? 'Сейчас указан кошелёк ' + deal.payoutAccount + '.'
            : 'Номер кошелька из 11–20 цифр. Без него выплата не начнётся.'}</small>
          {walletError && <p className="registration-error" role="alert">{walletError}</p>}
        </div>
        <button type="submit" disabled={busy}>{deal.payoutAccount ? 'Изменить кошелёк' : 'Сохранить кошелёк'}</button>
      </form>}

    {error && !dialog && <p className="registration-error" role="alert">{error}</p>}
    <div className="deal-actions">
      {role === 'CUSTOMER' && deal.status === 'PENDING_FUNDING' && <button type="button" onClick={reserve} disabled={busy}>
        {deposit?.status === 'PENDING' ? 'Перейти к оплате' : 'Зарезервировать оплату'}</button>}
      {party && list.some(item => item.status === 'PENDING') && <button type="button" className="order-keep" disabled={busy}
        onClick={() => act('/payments/sync', 'POST')}>Проверить статус оплаты</button>}
      {party && deal.status === 'ACCEPTED' && deal.payoutAccount && !payoutLive && <button type="button" disabled={busy}
        onClick={() => act('/payout', 'POST')}>Повторить выплату</button>}
      {party && funded && deal.cancelAgreedAt && (!refund || refund.status === 'CANCELED') && <button type="button" disabled={busy}
        onClick={() => act('/cancel', 'POST')}>Повторить возврат</button>}
      {party && funded && deal.cancelRequestedBy === role && !deal.cancelAgreedAt && <button type="button" className="order-keep"
        disabled={busy} onClick={() => act('/cancel/withdraw', 'POST')}>Отозвать предложение</button>}
      {party && funded && deal.cancelRequestedBy && deal.cancelRequestedBy !== role && !deal.cancelAgreedAt
        && <button type="button" className="order-keep" disabled={busy} onClick={() => setConfirm('agree')}>Подтвердить отмену</button>}
      {party && funded && !deal.cancelRequestedBy && <button type="button" className="order-keep" disabled={busy}
        onClick={() => setConfirm('propose')}>Предложить отмену</button>}
      {role === 'CUSTOMER' && deal.status === 'PENDING_FUNDING' && <button type="button" className="order-keep" disabled={busy}
        onClick={() => setConfirm('unpaid')}>Отменить сделку</button>}
    </div>
    {(deal.dispute || (party && canDispute))
      && <DealDispute dispute={deal.dispute} admin={role === 'ADMIN'} path={path} token={token} onChanged={onChanged} />}
    {dialog && <ConfirmDialog id="deal-cancel" heading={dialog.heading} keepLabel={dialog.keep} confirmLabel={dialog.confirm}
      busy={busy} error={error} onDismiss={() => {
        setConfirm(null)
        setError('')
      }} onConfirm={() => act('/cancel', 'POST')}>{dialog.text}</ConfirmDialog>}
  </section>
}
