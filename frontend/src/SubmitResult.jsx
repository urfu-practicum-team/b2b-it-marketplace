import { useRef, useState } from 'react'
import { send, uploadFiles, validateFiles } from './deals.js'
import DealFiles from './DealFiles.jsx'

function isWebLink(value) {
  try {
    const url = new URL(value)
    return (url.protocol === 'http:' || url.protocol === 'https:') && Boolean(url.hostname) && !/\s/.test(value)
  } catch {
    return false
  }
}

export default function SubmitResult({ dealId, token, onSubmitted }) {
  const [files, setFiles] = useState([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const uploaded = useRef(new Map())

  async function submit(event) {
    event.preventDefault()
    if (busy || !token) {
      return
    }
    const elements = event.currentTarget.elements
    const comment = elements.comment.value.trim()
    const resultUrl = elements.resultUrl.value.trim()
    if (!comment) {
      elements.comment.focus()
      setError('Опишите результат работы.')
      return
    }
    if (files.length === 0 && !resultUrl) {
      elements.resultUrl.focus()
      setError('Приложите файл или укажите ссылку на результат.')
      return
    }
    if (resultUrl && !isWebLink(resultUrl)) {
      elements.resultUrl.focus()
      setError('Укажите ссылку, которая начинается с http:// или https://.')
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
      const fileIds = await uploadFiles(token, 'DELIVERABLE', files, uploaded.current)
      const response = await send(token, '/deals/' + encodeURIComponent(dealId) + '/submissions', 'POST',
        { comment, fileIds, resultUrl: resultUrl || undefined })
      if (response.ok) {
        onSubmitted()
      } else if (response.status === 409) {
        setError('Статус сделки изменился. Обновите страницу.')
      } else {
        setError(response.status === 400 ? 'Проверьте описание, ссылку и файлы.' : 'Не удалось сдать результат. Повторите попытку.')
      }
    } catch (reason) {
      setError(reason.message === '413' ? 'Выберите файлы размером до 10 МБ.' : 'Не удалось отправить результат. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <section className="registration-panel proposal-panel" aria-labelledby="submit-result-heading">
    <h2 id="submit-result-heading">Сдать результат</h2>
    <form className="order-fields" onSubmit={submit} noValidate>
      <div className="registration-field">
        <label htmlFor="result-comment">Описание результата</label>
        <textarea id="result-comment" name="comment" rows="3" maxLength="5000" required aria-describedby="result-comment-hint" />
        <small id="result-comment-hint">Что сделано и как проверить результат по условиям приёмки.</small>
      </div>
      <div className="registration-field">
        <label htmlFor="result-url">Ссылка на результат</label>
        <input id="result-url" name="resultUrl" type="url" maxLength="2048" inputMode="url" placeholder="https://"
          aria-describedby="result-url-hint" />
        <small id="result-url-hint">Например, адрес готового сайта или репозитория. Укажите ссылку, приложите файлы или и то и другое.</small>
      </div>
      <DealFiles label="Файлы результата" files={files} setFiles={setFiles} busy={busy} setError={setError} />
      {error && <p className="registration-error" role="alert">{error}</p>}
      <button type="submit" disabled={busy || !token}>{busy ? 'Отправляем…' : 'Сдать результат'}</button>
    </form>
  </section>
}
