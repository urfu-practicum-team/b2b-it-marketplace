import { useEffect, useState } from 'react'
import { formatDateTime, send } from './deals.js'
import OrderSelect from './OrderSelect.jsx'

export const resolutions = {
  RELEASE_TO_EXECUTOR: 'Полная выплата исполнителю',
  REFUND_TO_CUSTOMER: 'Полный возврат заказчику',
}
const options = Object.entries(resolutions).map(([value, label]) => ({ value, label }))
export const executionLabels = {
  AWAITING_ACCOUNT: 'Ожидаем кошелёк исполнителя',
  PENDING: 'Ожидаем подтверждение платёжной системы',
  SUCCEEDED: 'Решение исполнено',
  FAILED: 'Ошибка исполнения',
}

export function DisputeDeadline({ dispute }) {
  const [now, setNow] = useState(Date.now)
  const due = Date.parse(dispute.slaDueAt)
  const overdue = (dispute.resolvedAt ? Date.parse(dispute.resolvedAt) : now) > due
  useEffect(() => {
    if (!dispute.resolvedAt && !overdue) {
      const timer = setTimeout(() => setNow(Date.now()), Math.min(due - Date.now() + 1, 2147483647))
      return () => clearTimeout(timer)
    }
  }, [dispute.resolvedAt, due, overdue])
  return <span>Срок решения — <time dateTime={dispute.slaDueAt}>{formatDateTime(dispute.slaDueAt)}</time>
    {overdue && <strong className="registration-error"> · Срок нарушен</strong>}</span>
}

export default function DisputeDecision({ dispute, admin, token, onChanged }) {
  const [resolution, setResolution] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event) {
    event.preventDefault()
    if (!admin || busy || !token) {
      return
    }
    const retry = dispute.executionStatus === 'FAILED'
    const field = event.currentTarget.elements.comment
    const comment = field?.value.trim()
    if (!retry && !comment) {
      field.focus()
      setError('Обоснуйте решение.')
      return
    }
    setBusy(true)
    setError('')
    try {
      const path = '/admin/disputes/' + dispute.id + (retry ? '/retry' : '/resolve')
      const response = await send(token, path, 'POST', retry ? undefined : { resolution, comment })
      if (response.ok) {
        onChanged()
      } else {
        setError(response.status === 409 ? 'Статус спора изменился. Обновите страницу.'
          : 'Не удалось выполнить действие. Проверьте данные и повторите попытку.')
      }
    } catch {
      setError('Ответ не получен. Обновите страницу, чтобы проверить состояние спора.')
    } finally {
      setBusy(false)
    }
  }

  return <>
    {dispute.resolution && <>
      <h3>Решение администратора от {formatDateTime(dispute.resolvedAt)}</h3>
      <strong>{resolutions[dispute.resolution]}</strong>
      <p className="dispute-text">{dispute.resolutionComment}</p>
      {dispute.executionStatus === 'FAILED'
        ? <p className="registration-error" role="alert">Ошибка исполнения. {dispute.executionError}</p>
        : <p role="status">{executionLabels[dispute.executionStatus]}</p>}
    </>}
    {admin && (dispute.status === 'OPEN' || dispute.executionStatus === 'FAILED') && <form className="order-fields" onSubmit={submit} noValidate>
      {dispute.status === 'OPEN' ? <>
        <div className="registration-field">
          <label htmlFor="resolution" id="resolution-label">Решение по спору</label>
          <OrderSelect id="resolution" value={resolution} options={options} onChange={setResolution}
            placeholder="Выберите решение" required disabled={busy} />
        </div>
        <div className="registration-field">
          <label htmlFor="resolution-comment">Обоснование решения</label>
          <textarea id="resolution-comment" name="comment" rows="3" maxLength="5000" required disabled={busy}
            aria-describedby="resolution-hint" />
          <small id="resolution-hint">Обе стороны увидят решение. После отправки изменить его нельзя.</small>
        </div>
        <button type="submit" disabled={!resolution || busy}>{busy ? 'Сохраняем…' : 'Сохранить и исполнить решение'}</button>
      </> : <button type="submit" disabled={busy}>{busy ? 'Отправляем…' : 'Повторить исполнение'}</button>}
      {error && <p className="registration-error" role="alert">{error}</p>}
    </form>}
  </>
}
