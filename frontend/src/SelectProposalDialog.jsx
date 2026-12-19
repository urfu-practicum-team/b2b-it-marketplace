import { useEffect, useRef } from 'react'
import { money, percent } from './deals.js'
import useOrderResource from './useOrderResource.js'

export default function SelectProposalDialog({ proposal, token, busy, error, onDismiss, onConfirm }) {
  const dialog = useRef(null)
  const keep = useRef(null)
  const commission = useOrderResource('/commission/current', token)
  useEffect(() => {
    const element = dialog.current
    element.showModal()
    keep.current.focus()
    return () => element.close()
  }, [])

  function dismiss() {
    if (!busy) {
      dialog.current.close()
      onDismiss()
    }
  }

  const rate = commission?.data?.ratePercent
  const fee = rate === undefined ? null : Math.round(proposal.price * rate) / 100

  return <dialog ref={dialog} className="order-dialog" role="alertdialog" aria-labelledby="select-proposal-heading"
    aria-describedby="select-proposal-description" onCancel={event => {
      event.preventDefault()
      dismiss()
    }}>
    <h2 id="select-proposal-heading">Выбрать исполнителя?</h2>
    <p id="select-proposal-description">{proposal.executor.displayName} выполнит задание за {money.format(proposal.price)}.
      Остальные отклики будут отклонены, а приём откликов завершится.</p>
    {fee !== null && <p>Комиссия платформы {percent.format(rate)} %: {money.format(fee)}.
      Исполнитель получит {money.format(proposal.price - fee)}.</p>}
    {error && <p className="registration-error" role="alert">{error}</p>}
    <div className="order-actions">
      <button ref={keep} type="button" className="order-keep" onClick={dismiss} disabled={busy}>Не выбирать</button>
      <button type="button" className="order-confirm" onClick={onConfirm} disabled={busy}>{busy ? 'Выбираем…' : 'Выбрать исполнителя'}</button>
    </div>
  </dialog>
}
