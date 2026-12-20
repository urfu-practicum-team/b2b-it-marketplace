import { useRef, useState } from 'react'
import { maxFileSize, maxResultFiles, send } from './deals.js'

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
      <div className="deal-files">
        <strong id="result-files-label">Файлы результата</strong>
        <div className="portfolio-attachment">
          <label className="file-picker">
            <input id="result-files" className="visually-hidden" type="file" multiple disabled={busy}
              aria-labelledby="result-files-label" aria-describedby="result-files-hint" onChange={event => {
                const picked = [...event.target.files]
                event.target.value = ''
                if (picked.length) {
                  setFiles(current => [...current, ...picked])
                  setError('')
                }
              }} />
            {files.length ? 'Добавить файлы' : 'Прикрепить файлы'}
          </label>
          <span id="result-files-hint" className="registration-hint">До 20 файлов, каждый не больше 10 МБ</span>
        </div>
        {files.map((file, index) => <div className="portfolio-attachment" key={index + file.name}>
          <span>{file.name}</span>
          <button type="button" className="attachment-remove" aria-label={'Убрать ' + file.name} disabled={busy}
            onClick={() => setFiles(current => current.filter((_, position) => position !== index))}>Убрать</button>
        </div>)}
      </div>
      {error && <p className="registration-error" role="alert">{error}</p>}
      <button type="submit" disabled={busy || !token}>{busy ? 'Отправляем…' : 'Сдать результат'}</button>
    </form>
  </section>
}
