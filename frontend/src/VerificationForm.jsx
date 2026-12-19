import { useState } from 'react'
import { send, maxFileSize } from './deals.js'
import useOrderResource from './useOrderResource.js'

const documents = [
  { name: 'passport', label: 'Скан паспорта', purpose: 'PASSPORT' },
  { name: 'innDocument', label: 'Документ ИНН (необязательно)', purpose: 'INN_DOC' },
]

async function upload(token, file, purpose) {
  const body = new FormData()
  body.append('file', file)
  body.append('purpose', purpose)
  const response = await fetch('/api/v1/files', { method: 'POST', headers: { Authorization: 'Bearer ' + token }, body })
  if (!response.ok) {
    return null
  }
  return (await response.json()).id
}

export default function VerificationForm({ user, token, onSent }) {
  const [attempt, setAttempt] = useState(0)
  const profile = useOrderResource('/executors/me', token, attempt)
  const [documentsByName, setDocuments] = useState({})
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const portfolio = profile?.data?.portfolio ?? []
  const verified = profile?.data?.verificationStatus === 'VERIFIED'

  async function submit(event) {
    event.preventDefault()
    if (busy || !token || !profile?.data || verified) {
      return
    }
    const inn = event.currentTarget.elements.inn.value.trim()
    const errors = []
    if (!documentsByName.passport) {
      errors.push('Прикрепите скан паспорта.')
    }
    if (!/^\d{12}$/.test(inn)) {
      errors.push('Введите 12 цифр ИНН.')
    }
    if (!portfolio.length) {
      errors.push('Добавьте работу в портфолио.')
    }
    for (const { name, label } of documents) {
      const file = documentsByName[name]?.file
      if (file && (!file.size || file.size > maxFileSize || !/\.(pdf|png|jpe?g)$/i.test(file.name))) {
        errors.push(label + ' — нужен непустой PDF, JPG или PNG до 10 МБ.')
      }
    }
    if (errors.length) {
      setError(errors.join(' '))
      return
    }
    setBusy(true)
    setError('')
    try {
      const input = { inn }
      for (const { name, purpose, label } of documents) {
        const document = documentsByName[name]
        if (!document) {
          continue
        }
        const id = document.id || await upload(token, document.file, purpose)
        if (!id) {
          setError(label + ' — не удалось загрузить файл. Проверьте формат и повторите попытку.')
          return
        }
        setDocuments(current => ({ ...current, [name]: { ...document, id } }))
        input[name === 'passport' ? 'passportFileId' : 'innFileId'] = id
      }
      const result = await send(token, '/verification-requests', 'POST', input)
      if (result.ok) {
        onSent(result.data)
      } else if (result.status === 409) {
        setError('Заявка уже существует. Обновите страницу, чтобы увидеть статус.')
      } else {
        setError(result.status === 400 && result.data.message || 'Не удалось отправить заявку. Проверьте данные.')
      }
    } catch {
      setError('Не удалось подтвердить отправку. Проверьте соединение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  if (verified) {
    return <><h2>Проверен</h2><a className="profile-link" href="/orders">Перейти к заданиям</a></>
  }

  return <form onSubmit={submit} noValidate>
    <fieldset className="registration-fields" disabled={!token || busy}>
      <h2>Новая заявка</h2>
      <p>Заявитель — {user.fullName}</p>
      <div className="registration-field">
        <label htmlFor="verification-inn">ИНН</label>
        <input id="verification-inn" name="inn" inputMode="numeric" maxLength="12" required aria-describedby="inn-format" />
        <small className="registration-hint" id="inn-format">12 цифр</small>
      </div>
      {documents.map(({ name, label }) => <div className="verification-file" key={name}>
        <strong>{label}</strong>
        <div className="portfolio-attachment">
          {documentsByName[name] ? <>
            <span>{documentsByName[name].file.name}</span>
            <button type="button" className="attachment-remove" aria-label={'Убрать ' + label}
              onClick={() => setDocuments(current => ({ ...current, [name]: null }))}>Убрать</button>
          </> : <label className="file-picker">
            <input type="file" className="visually-hidden" accept=".pdf,.jpg,.jpeg,.png" aria-label={label}
              required={name === 'passport'} onChange={event => {
                const file = event.target.files[0]
                if (file) {
                  setDocuments(current => ({ ...current, [name]: { file } }))
                }
              }} />
            Прикрепить файл
          </label>}
          <span className="registration-hint">PDF, JPG или PNG до 10 МБ</span>
        </div>
      </div>)}
      <div className="registration-field">
        <strong>Портфолио</strong>
        {profile?.error ? <p role="alert">Не удалось загрузить портфолио. <button type="button" onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
          : !profile ? <p>Загружаем работы…</p>
            : portfolio.length ? <ul>{portfolio.map(work => <li key={work.id}>{work.title}</li>)}</ul>
              : <a className="profile-link" href="/profile">Добавьте хотя бы одну работу в профиле</a>}
      </div>
      {error && <p role="alert" className="registration-error">{error}</p>}
      <button type="submit" disabled={!profile?.data}>{busy ? 'Отправляем…' : 'Отправить заявку'}</button>
    </fieldset>
  </form>
}
