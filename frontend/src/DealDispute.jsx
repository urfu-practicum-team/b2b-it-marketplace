import { useRef, useState } from 'react'
import DealFiles from './DealFiles.jsx'
import DisputeDecision, { DisputeDeadline } from './DisputeDecision.jsx'
import { formatDateTime, send, uploadFiles, validateFiles } from './deals.js'
import { Download } from './Portfolio.jsx'

export default function DealDispute({ deal, admin, path, token, onChanged }) {
  const { dispute, customer, executor } = deal
  const [expanded, setExpanded] = useState(false)
  const [files, setFiles] = useState([])
  const uploaded = useRef(new Map())
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  if (dispute) {
    return <article className="submission-item">
      <h3>Спор от {formatDateTime(dispute.openedAt)}</h3>
      <dl className="deal-terms">
        {[['Заказчик', customer], ['Исполнитель', executor]].map(([label, party]) =>
          <div key={label}>
            <dt>{label}{dispute.openedBy === party.id && <strong className="dispute-initiator"> · Инициатор спора</strong>}</dt>
            <dd>{party.name ?? '—'}</dd>
          </div>)}
      </dl>
      <DisputeDeadline dispute={dispute} />
      <p className="dispute-text">{dispute.reason}</p>
      {dispute.files.map(file => <Download key={file.id} file={file} token={token} />)}
      {dispute.status === 'OPEN' && <p className="deal-hint">Приёмка и выплата приостановлены до решения администратора.</p>}
      {(admin || dispute.resolution) && <DisputeDecision dispute={dispute} admin={admin} token={token} onChanged={onChanged} />}
    </article>
  }

  async function submit(event) {
    event.preventDefault()
    if (busy) {
      return
    }
    const field = event.currentTarget.elements.reason
    const reason = field.value.trim()
    if (!reason) {
      field.focus()
      setError('Укажите причину спора.')
      return
    }
    const fileError = validateFiles(files)
    if (fileError) {
      setError(fileError)
      return
    }
    setBusy(true)
    setError('')
    try {
      const fileIds = await uploadFiles(token, 'DISPUTE', files, uploaded.current)
      const response = await send(token, path + '/disputes', 'POST', { reason, fileIds })
      if (response.ok) {
        onChanged()
      } else if (response.data.code === 'PAYOUT_IN_PROGRESS') {
        setError(response.data.message)
      } else {
        setError(response.status === 409 ? 'Статус сделки изменился. Обновите страницу.'
          : 'Не удалось открыть спор. Проверьте причину и материалы.')
      }
    } catch {
      setError('Не удалось отправить обращение. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <div className="submission-item">
    <div><button type="button" className="order-keep" aria-expanded={expanded} disabled={busy}
      onClick={() => setExpanded(!expanded)}>{expanded ? 'Свернуть обращение' : 'Открыть спор'}</button></div>
    <div hidden={!expanded}>
      <form className="order-fields" onSubmit={submit} noValidate>
        <div className="registration-field">
          <label htmlFor="dispute-reason">Причина спора</label>
          <textarea id="dispute-reason" name="reason" rows="3" maxLength="5000" required disabled={busy}
            aria-describedby="dispute-hint" />
          <small id="dispute-hint">Приёмка и выплата приостановятся. У администратора будет 72 часа на решение. Обе стороны увидят обращение и файлы.</small>
        </div>
        <DealFiles label="Материалы спора (необязательно)" files={files} setFiles={setFiles} busy={busy} setError={setError} />
        {error && <p className="registration-error" role="alert">{error}</p>}
        <button type="submit" disabled={busy}>{busy ? 'Отправляем…' : 'Отправить обращение'}</button>
      </form>
    </div>
  </div>
}
