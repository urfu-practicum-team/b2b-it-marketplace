import { useState } from 'react'
import { webAddress } from './webAddress.js'

const maxFileSize = 10 * 1024 * 1024

export default function Portfolio({ initialItems, token, editable }) {
  const [items, setItems] = useState(initialItems)
  const [editing, setEditing] = useState(null)
  const [notice, setNotice] = useState('')

  function edit(item) {
    setEditing(item)
    setNotice('')
  }

  function saved(item) {
    setItems(current => current.some(work => work.id === item.id)
      ? current.map(work => work.id === item.id ? item : work)
      : [item, ...current])
    setEditing(null)
    setNotice('Работа сохранена.')
  }

  return <section className="portfolio registration-fields" aria-label="Портфолио">
    <div className="portfolio-heading">
      <h2>Портфолио</h2>
      {editable && !editing && <button className="account-logout" type="button"
        disabled={!token} onClick={() => edit({})}>Добавить работу</button>}
    </div>
    {!items.length && !editing && <p>Работ пока нет.</p>}
    {notice && <p role="status">{notice}</p>}
    {editing && <PortfolioForm key={editing.id || 'new'} item={editing} token={token}
      onCancel={() => setEditing(null)} onSave={saved} />}
    {items.map(item => {
      const link = webAddress(item.projectUrl || '')
      return <article key={item.id} className="portfolio-work">
        <h3>{link ? <a className="profile-link" href={link}>
          {item.title}<span aria-hidden="true">{'\u00a0'}↗</span>
        </a> : item.title}</h3>
        {item.description && <p className="profile-bio">{item.description}</p>}
        {item.completedYear && <p>Год завершения — {item.completedYear}</p>}
        {item.files.map(file => <Download key={file.id} file={file} token={token} />)}
        {editable && !editing && <button className="account-logout" type="button"
          disabled={!token} onClick={() => edit(item)}>Редактировать работу</button>}
      </article>
    })}
  </section>
}

function PortfolioForm({ item, token, onSave, onCancel }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [uploaded, setUploaded] = useState(null)
  const [existingFiles, setExistingFiles] = useState(item.files || [])
  const [selectedFile, setSelectedFile] = useState(null)
  const [address, setAddress] = useState(item.projectUrl || '')
  const [checkedAddress, setCheckedAddress] = useState(false)
  const projectUrl = webAddress(address)
  const urlError = projectUrl === null ? 'Введите адрес проекта, например github.com/user/repo.'
    : projectUrl.length > 500 ? 'Адрес проекта вместе с протоколом должен содержать не более 500 символов.' : ''

  async function submit(event) {
    event.preventDefault()
    if (!token || busy) return
    const form = event.currentTarget
    const data = new FormData(form)
    const file = selectedFile
    if (urlError) {
      setCheckedAddress(true)
      form.elements.projectUrl.focus()
      return
    }
    if (!projectUrl && !file && !existingFiles.length) {
      setError('Укажите ссылку на проект или прикрепите файл.')
      return
    }
    if (file && (!file.size || file.size > maxFileSize)) {
      setError('Выберите непустой файл размером до 10 МБ.')
      return
    }
    setError('')
    setBusy(true)
    const headers = { Authorization: 'Bearer ' + token }
    let savingWork = false
    try {
      let fileIds = existingFiles.map(f => f.id)
      if (file) {
        let id = uploaded?.id
        if (!id) {
          const body = new FormData()
          body.append('purpose', 'PORTFOLIO')
          body.append('file', file)
          const response = await fetch('/api/v1/files', { method: 'POST', headers, body })
          if (!response.ok) throw new Error(String(response.status))
          id = (await response.json()).id
          setUploaded({ id })
        }
        fileIds = [id]
      }
      savingWork = true
      const body = JSON.stringify({
        title: data.get('title').trim(),
        description: data.get('description').trim() || undefined,
        completedYear: item.completedYear ?? undefined,
        projectUrl: projectUrl || null, fileIds,
      })
      const path = '/api/v1/executors/me/portfolio'
      const response = await fetch(item.id ? path + '/' + item.id : path, {
        method: item.id ? 'PUT' : 'POST',
        headers: { ...headers, 'Content-Type': 'application/json' },
        body,
      })
      if (!response.ok) throw new Error(String(response.status))
      onSave(await response.json())
    } catch (reason) {
      setError(reason.message === '413' ? 'Выберите файл размером до 10 МБ.'
        : savingWork ? 'Не удалось сохранить работу. Проверьте название и повторите попытку.'
          : 'Не удалось загрузить файл. Повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <form onSubmit={submit}>
    <fieldset className="registration-fields" disabled={!token || busy}>
      <legend>{item.id ? 'Редактирование работы' : 'Новая работа'}</legend>
      <label className="registration-field">Название работы
        <input name="title" defaultValue={item.title} required maxLength={200} pattern=".*\S.*" />
      </label>
      <div className="registration-field">
        <label htmlFor="project-url">Ссылка на проект</label>
        <input id="project-url" name="projectUrl" inputMode="url" maxLength={500} placeholder="github.com/user/repo"
          value={address} onChange={event => setAddress(event.target.value)} onBlur={() => setCheckedAddress(true)}
          aria-invalid={checkedAddress && urlError ? true : undefined}
          aria-describedby={checkedAddress && urlError ? 'project-url-error' : undefined} />
        {checkedAddress && urlError && <p className="registration-error" id="project-url-error" role="alert">{urlError}</p>}
      </div>
      <label className="registration-field">Что вы сделали
        <textarea name="description" defaultValue={item.description} />
      </label>
      {!selectedFile && !existingFiles.length && <div className="portfolio-attachment">
        <label className="file-picker">
          <input className="visually-hidden" type="file" name="attachment" aria-describedby="attachment-size"
            onChange={event => {
              const file = event.target.files[0]
              if (!file) return
              setSelectedFile(file)
              setUploaded(null)
              setExistingFiles([])
              setError('')
            }} />
          Прикрепить файл
        </label>
        <span id="attachment-size" className="registration-hint">до 10 МБ</span>
      </div>}
      {selectedFile && <div className="portfolio-attachment">
        <span>{selectedFile.name}</span>
        <button type="button" className="attachment-remove" onClick={() => {
          setSelectedFile(null)
          setUploaded(null)
          setError('')
        }}>Убрать</button>
      </div>}
      {existingFiles.map(file => <div className="portfolio-attachment" key={file.id}>
        <span>{file.originalName}</span>
        <button type="button" className="attachment-remove" aria-label={'Убрать ' + file.originalName}
          onClick={() => setExistingFiles(current => current.filter(f => f.id !== file.id))}>Убрать</button>
      </div>)}
      {error && <p role="alert" className="registration-error">{error}</p>}
      <div className="profile-actions">
        <button type="submit">{busy ? 'Сохраняем…' : 'Сохранить работу'}</button>
        <button type="button" className="account-logout" onClick={onCancel}>Отмена</button>
      </div>
    </fieldset>
  </form>
}

export function Download({ file, token }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function download() {
    setBusy(true)
    setError('')
    try {
      const response = await fetch('/api/v1/files/' + file.id, { headers: { Authorization: 'Bearer ' + token } })
      if (!response.ok) throw new Error()
      const url = URL.createObjectURL(await response.blob())
      const link = document.createElement('a')
      link.href = url
      link.download = file.originalName
      link.click()
      setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch {
      setError('Не удалось скачать файл. Повторите попытку.')
    } finally {
      setBusy(false)
    }
  }
  return <div>
    <button className="portfolio-download" type="button" onClick={download} disabled={!token || busy}
      aria-label={(busy ? 'Скачиваем ' : 'Скачать ') + file.originalName}>
      <svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"
        strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
        <path d="M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4" />
      </svg>
      <span>{file.originalName}</span>
    </button>
    {error && <p className="registration-error" role="alert">{error}</p>}
  </div>
}
