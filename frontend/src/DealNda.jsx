import { useLayoutEffect, useRef, useState } from 'react'
import { formatDateTime } from './deals.js'
import useOrderResource from './useOrderResource.js'

const statuses = { SENT: 'Ожидает решения', ACCEPTED: 'Принят', REJECTED: 'Отклонён' }

export default function DealNda({ path, token, role, required }) {
  const [reading, setReading] = useState(false)
  const heading = useRef(null)
  const [attempt, setAttempt] = useState(0)
  const result = useOrderResource(path, token, attempt)
  const [preview, setPreview] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const nda = result?.data
  const canDecide = role === 'EXECUTOR' && nda?.status === 'SENT'
  const headers = { Authorization: 'Bearer ' + token }

  function dismiss() {
    setReading(false)
    setPreview(null)
    setError('')
  }

  function reload() {
    dismiss()
    heading.current?.focus()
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

  return <section className="nda-row" aria-labelledby="nda-heading">
    <strong ref={heading} id="nda-heading" tabIndex={-1}>Соглашение о неразглашении (NDA)</strong>
    {required && !nda && <span className="deal-hint">Требуется</span>}
    {!result ? <span role="status">Загружаем…</span>
      : result.error === '404' ? <>
        {role === 'CUSTOMER'
          ? <button type="button" className="nda-open" disabled={busy} onClick={() => request('preview')}>
            {busy && !preview ? 'Формируем…' : 'Сформировать NDA'}
          </button>
          : <span className="deal-hint">Пока не направлено</span>}
      </> : result.error ? <>
        <span role="alert">Не удалось загрузить NDA.</span>
        <button type="button" className="nda-open" onClick={reload}>Повторить</button>
      </> : <>
        <span role="status">{statuses[nda.status]}</span>
        <span className="deal-hint">Направлен {formatDateTime(nda.createdAt)}</span>
        {nda.decidedAt && <span className="deal-hint">Решение принято {formatDateTime(nda.decidedAt)}</span>}
        <button type="button" className="nda-open" onClick={() => setReading(true)}>
          {canDecide ? 'Рассмотреть NDA' : 'Открыть документ'}
        </button>
      </>}
    {preview || (reading && nda) ? <NdaDialog text={preview?.text ?? nda.renderedBody} preview={preview}
      canDecide={canDecide} busy={busy} error={error} onDismiss={dismiss} request={request} heading={heading} />
      : error && <span role="alert">{error}</span>}
  </section>
}

function NdaDialog({ text, preview, canDecide, busy, error, onDismiss, request, heading }) {
  const dialog = useRef(null)
  useLayoutEffect(() => {
    const element = dialog.current
    const trigger = document.activeElement
    const fallback = heading.current
    element.showModal()
    element.querySelector('h2').focus()
    return () => {
      element.close()
      if (trigger.isConnected && !trigger.disabled && trigger !== document.body) {
        trigger.focus()
      } else {
        fallback.focus()
      }
    }
  }, [heading])

  return <dialog ref={dialog} className="order-dialog nda-dialog" aria-labelledby="nda-title" onCancel={event => {
    event.preventDefault()
    if (!busy) {
      onDismiss()
    }
  }}>
    <h2 id="nda-title" tabIndex={-1}>{preview ? 'Предпросмотр NDA' : 'Соглашение о неразглашении'}</h2>
    <p className="nda-text">{text}</p>
    {preview && <p className="deal-hint">Направить NDA можно один раз. После отправки текст нельзя изменить.</p>}
    {canDecide && <p className="deal-hint">Решение нельзя изменить. Оно не влияет на ход сделки и оплату.</p>}
    {error && <p role="alert">{error}</p>}
    <div className="deal-actions">
      {preview && <button type="button" className="order-confirm" disabled={busy} onClick={() => request('send')}>Направить NDA</button>}
      {canDecide && <>
        <button type="button" className="order-confirm" disabled={busy} onClick={() => request('decision', 'ACCEPTED')}>Принять условия</button>
        <button type="button" className="order-keep" disabled={busy} onClick={() => request('decision', 'REJECTED')}>Отклонить NDA</button>
      </>}
      <button type="button" className="order-keep" disabled={busy} onClick={onDismiss}>{preview ? 'Отмена' : 'Закрыть'}</button>
    </div>
  </dialog>
}
