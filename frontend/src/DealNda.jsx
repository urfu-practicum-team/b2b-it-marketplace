import { useState } from 'react'
import { formatDateTime } from './deals.js'
import useOrderResource from './useOrderResource.js'

const statuses = { SENT: 'Ожидает решения', ACCEPTED: 'Принят', REJECTED: 'Отклонён' }

export default function DealNda({ path, token, role }) {
  const [attempt, setAttempt] = useState(0)
  const result = useOrderResource(path, token, attempt)
  const [preview, setPreview] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const nda = result?.data
  const headers = { Authorization: 'Bearer ' + token }

  function reload() {
    setPreview(null)
    setAttempt(n => n + 1)
  }

  async function request(action, status) {
    if (busy) {
      return
    }
    setBusy(true)
    setError('')
    try {
      const options = { method: action === 'preview' ? 'GET' : 'POST', headers }
      if (action === 'decision') {
        headers['Content-Type'] = 'application/json'
        options.body = JSON.stringify({ status })
      } else if (action === 'send') {
        headers['If-Match'] = preview.tag
      }
      const suffix = action === 'send' ? '' : '/' + action
      const response = await fetch('/api/v1' + path + suffix, options)
      if (response.status === 409) {
        reload()
      } else if (response.status === 412) {
        setPreview(null)
        setError('Текст NDA изменился. Откройте предпросмотр ещё раз.')
      } else if (!response.ok) {
        setError('Не удалось выполнить действие с NDA. Повторите попытку.')
      } else if (action === 'preview') {
        const tag = response.headers.get('ETag')
        if (!tag) {
          setError('Не удалось проверить текст NDA. Повторите попытку.')
          return
        }
        setPreview({ text: await response.text(), tag })
      } else {
        reload()
      }
    } catch {
      setError('Не удалось связаться с сервером. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <section className="registration-panel proposal-panel" aria-labelledby="nda-heading" aria-busy={busy}>
    <div className="order-heading">
      <h2 id="nda-heading">Соглашение о неразглашении (NDA)</h2>
      {nda && <span role="status">{statuses[nda.status]}</span>}
    </div>
    {!result ? <p role="status">Загружаем NDA…</p>
      : result.error === '404' ? role === 'CUSTOMER' ? <>
        {preview && <p className="nda-text">{preview.text}</p>}
        <p className="deal-hint">Направить NDA можно один раз. После отправки текст нельзя изменить.</p>
        <div className="deal-actions">
          {preview ? <>
            <button type="button" className="order-confirm" disabled={busy} onClick={() => request('send')}>Направить NDA</button>
            <button type="button" className="order-keep" disabled={busy} onClick={() => {
              setPreview(null)
              setError('')
            }}>Отмена</button>
          </> : <button type="button" className="order-keep" disabled={busy} onClick={() => request('preview')}>Предпросмотр NDA</button>}
        </div>
      </> : <p className="deal-hint">Заказчик пока не направил NDA.</p>
      : result.error ? <p role="alert">Не удалось загрузить NDA. <button type="button" onClick={reload}>Повторить</button></p>
      : <>
        <div className="deal-actions deal-hint nda-times">
          <span>Направлен {formatDateTime(nda.createdAt)}</span>
          {nda.decidedAt && <span>Решение принято {formatDateTime(nda.decidedAt)}</span>}
        </div>
        <p className="nda-text">{nda.renderedBody}</p>
        {role === 'EXECUTOR' && nda.status === 'SENT' && <>
          <p className="deal-hint">Решение нельзя изменить. Оно не влияет на ход сделки и оплату.</p>
          <div className="deal-actions">
            <button type="button" className="order-confirm" disabled={busy} onClick={() => request('decision', 'ACCEPTED')}>Принять условия</button>
            <button type="button" className="order-keep" disabled={busy} onClick={() => request('decision', 'REJECTED')}>Отклонить NDA</button>
          </div>
        </>}
      </>}
    {error && <p role="alert">{error}</p>}
  </section>
}
