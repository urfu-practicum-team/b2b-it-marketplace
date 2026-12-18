import { useRef, useState } from 'react'
import { maxFileSize, maxResultFiles, send } from './deals.js'

export default function SubmitResult({ dealId, token, onSubmitted }) {
  const [files, setFiles] = useState([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const uploaded = useRef(new Map())
  const input = useRef(null)

  async function submit(event) {
    event.preventDefault()
    if (busy || !token) {
      return
    }
    const comment = event.currentTarget.elements.comment.value.trim()
    if (files.length === 0) {
      input.current.focus()
      setError('Прикрепите хотя бы один файл с результатом.')
      return
    }
    if (files.length > maxResultFiles) {
      setError('Можно прикрепить не больше ' + maxResultFiles + ' файлов.')
      return
    }
    if (files.some(file => !file.size || file.size > maxFileSize)) {
      setError('Каждый файл должен быть непустым и не больше 10 МБ.')
      return
    }
    setBusy(true)
    setError('')
    try {
      const fileIds = []
      for (const file of files) {
        let id = uploaded.current.get(file)
        if (!id) {
          const body = new FormData()
          body.append('purpose', 'DELIVERABLE')
          body.append('file', file)
          const response = await fetch('/api/v1/files', { method: 'POST', headers: { Authorization: 'Bearer ' + token }, body })
          if (!response.ok) {
            throw new Error(String(response.status))
          }
          id = (await response.json()).id
          uploaded.current.set(file, id)
        }
        fileIds.push(id)
      }
      const response = await send(token, '/deals/' + encodeURIComponent(dealId) + '/submissions', 'POST',
        { comment: comment || undefined, fileIds })
      if (response.ok) {
        onSubmitted()
      } else if (response.status === 409) {
        setError('Статус сделки изменился. Обновите страницу.')
      } else {
        setError(response.status === 400 ? 'Проверьте комментарий и файлы.' : 'Не удалось сдать результат. Повторите попытку.')
      }
    } catch (reason) {
      setError(reason.message === '413' ? 'Выберите файлы размером до 10 МБ.' : 'Не удалось отправить результат. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <section className="registration-panel proposal-panel" aria-labelledby="submit-result-heading">
    <h2 id="submit-result-heading">Сдать результат</h2>
    <form className="order-fields" onSubmit={submit}>
      <div className="registration-field">
        <label htmlFor="result-comment">Комментарий</label>
        <textarea id="result-comment" name="comment" rows="3" maxLength="5000" />
      </div>
      <div className="registration-field">
        <label htmlFor="result-files">Файлы результата</label>
        <input id="result-files" ref={input} type="file" multiple onChange={event => setFiles([...event.target.files])}
          aria-describedby="result-files-hint" />
        <small id="result-files-hint">До 20 файлов, каждый не больше 10 МБ.</small>
      </div>
      {error && <p className="registration-error" role="alert">{error}</p>}
      <button type="submit" disabled={busy || !token}>{busy ? 'Отправляем…' : 'Сдать результат'}</button>
    </form>
  </section>
}
