import { useState } from 'react'
import { EditableSkills, levels } from './SkillTags.jsx'

export const availability = { AVAILABLE: 'Готов к работе', BUSY: 'Занят', UNAVAILABLE: 'Недоступен' }

function Editor({ title, button, success, disabled, onSave, children }) {
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  async function submit(event) {
    event.preventDefault()
    if (busy || disabled) return
    const values = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    setMessage('')
    setError('')
    try {
      await onSave(values)
      setMessage(success)
    } catch (reason) {
      setError(reason.message === '400'
        ? 'Проверьте значения полей и повторите сохранение.'
        : 'Не удалось сохранить изменения. Попробуйте ещё раз.')
    } finally {
      setBusy(false)
    }
  }
  function clearFeedback() {
    setError('')
    setMessage('')
  }
  return <form className="profile-form" aria-label={title} onSubmit={submit} onChange={clearFeedback}
    onClick={event => { if (event.target.type === 'button') clearFeedback() }}>
    <fieldset className="registration-fields" disabled={disabled || busy}>
      <h2>{title}</h2>
      {children}
      {error && <p role="alert" className="registration-error">{error}</p>}
      {message && <p role="status">{message}</p>}
      <button type="submit">{busy ? 'Сохраняем…' : button}</button>
    </fieldset>
  </form>
}

function Field({ label, name, value, multiline, ...props }) {
  const Control = multiline ? 'textarea' : 'input'
  return <div className="registration-field">
    <label htmlFor={name}>{label}</label>
    <Control id={name} name={name} defaultValue={value ?? ''} {...props} />
  </div>
}

function optional(value) {
  return value?.trim() || null
}

function companyWebsite(raw) {
  const input = raw.trim()
  if (!input) return ''
  const hasScheme = /^https?:\/\//i.test(input)
  const address = hasScheme ? input : 'https://' + input
  const authority = input.replace(/^https?:\/\//i, '').split(/[/?#]/, 1)[0]
  if (!authority || authority.endsWith(':') || authority.includes('@') || /[\s\\]/.test(input)) return null
  if (!hasScheme && !authority.includes('.')) return null
  try {
    const url = new URL(address)
    const labels = url.hostname.replace(/\.$/, '').split('.')
    if (!url.hostname.startsWith('[') && labels.some(label => !/^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$/i.test(label))) return null
    return address
  } catch {
    return null
  }
}

export function CustomerForm({ profile, disabled, save }) {
  const { company } = profile
  const [website, setWebsite] = useState(company?.website ?? '')
  const [checkedWebsite, setCheckedWebsite] = useState(false)
  const address = companyWebsite(website)
  const websiteError = address === null ? 'Введите домен или адрес сайта с http:// или https://, например example.ru.'
    : address.length > 255 ? 'Полный адрес сайта вместе с протоколом должен содержать не более 255 символов.' : ''
  const [companyRequired, setCompanyRequired] = useState(Boolean(company?.inn || company?.website || company?.description))
  function checkCompany(event) {
    const { inn, website, description } = event.currentTarget.form.elements
    setCompanyRequired(Boolean(inn.value.trim() || website.value.trim() || description.value.trim()))
  }
  async function submit(values) {
    await save({
      jobTitle: optional(values.jobTitle),
      company: values.name.trim() ? {
        name: values.name.trim(), inn: optional(values.inn),
        website: address || null, description: optional(values.description),
      } : null,
    })
    setWebsite(address || '')
  }
  return <Editor title="Профиль заказчика" button="Сохранить профиль" success="Профиль сохранён." disabled={disabled} onSave={submit}>
    <Field name="jobTitle" label="Должность" value={profile.jobTitle} maxLength={120} />
    <fieldset className="registration-fields" onChange={checkCompany}>
      <legend>Компания</legend>
      <Field name="name" label="Название компании" value={company?.name} required={companyRequired} pattern=".*\S.*" maxLength={255} />
      <Field name="inn" label="ИНН" value={company?.inn} inputMode="numeric" pattern="[0-9]{10}([0-9]{2})?" title="10 или 12 цифр" />
      <div className="registration-field">
        <label htmlFor="website">Сайт</label>
        <input id="website" name="website" inputMode="url" autoComplete="url" maxLength={255}
          value={website} onChange={event => setWebsite(event.target.value)}
          ref={input => { input?.setCustomValidity(websiteError) }}
          onInvalid={() => setCheckedWebsite(true)} onBlur={() => setCheckedWebsite(true)}
          aria-invalid={checkedWebsite && websiteError ? true : undefined}
          aria-describedby={checkedWebsite && websiteError ? 'website-error' : undefined} />
        {checkedWebsite && websiteError && <p role="alert" className="registration-error" id="website-error">{websiteError}</p>}
      </div>
      <Field name="description" label="Описание компании" value={company?.description} multiline />
    </fieldset>
  </Editor>
}

export function ExecutorForm({ profile, disabled, save }) {
  const [student, setStudent] = useState(Boolean(profile.isStudent))
  const [university, setUniversity] = useState(profile.university ?? '')
  function submit(values) {
    return save({
      displayName: values.displayName.trim(), headline: optional(values.headline), bio: optional(values.bio),
      hourlyRate: values.hourlyRate === '' ? null : Number(values.hourlyRate),
      experienceYears: values.experienceYears === '' ? null : Number(values.experienceYears),
      availability: values.availability, isStudent: student, university: optional(university),
    })
  }
  return <Editor title="Профессиональные сведения" button="Сохранить профиль" success="Профиль сохранён." disabled={disabled} onSave={submit}>
    <Field name="displayName" label="Отображаемое имя" value={profile.displayName} required pattern=".*\S.*" maxLength={120} />
    <Field name="headline" label="Специализация" value={profile.headline} maxLength={200} />
    <div className="registration-field">
      <Field name="bio" label="О себе и своём опыте" value={profile.bio} multiline aria-describedby="bio-hint" />
      <p className="registration-hint" id="bio-hint">Какие задачи вы решаете? Приведите пример проекта, свою роль и результат.</p>
    </div>
    <Field name="experienceYears" label="Опыт, лет" value={profile.experienceYears} type="number" min="0" max="60" />
    <Field name="hourlyRate" label="Ставка в час, ₽" value={profile.hourlyRate} type="number" min="0" max="99999999.99" step="0.01" />
    <label className="profile-select">Доступность
      <select name="availability" defaultValue={profile.availability}>{Object.entries(availability).map(([key, label]) =>
        <option key={key} value={key}>{label}</option>)}</select>
    </label>
    <label><input type="checkbox" name="isStudent" checked={student} onChange={event => setStudent(event.target.checked)} /> Я учусь в вузе</label>
    {student && <div className="registration-field">
      <label htmlFor="university">Вуз</label>
      <input id="university" value={university} maxLength={200} onChange={event => setUniversity(event.target.value)} />
    </div>}
  </Editor>
}

function skillRows(selected) {
  return (selected ?? []).map(({ skill, level, yearsExperience }) => ({ skillId: skill.id, level, yearsExperience }))
}

export function SkillsForm({ selected, catalog, disabled, save, reload }) {
  const [rows, setRows] = useState(() => skillRows(selected))
  const [draft, setDraft] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const remaining = catalog.filter(skill => !rows.some(row => row.skillId === skill.id))
  const editing = draft?.mode === 'edit'
  const skillName = id => catalog.find(skill => skill.id === id)?.name
  function open(next) {
    setError('')
    setNotice('')
    setDraft(next)
  }
  async function persist(next, reordering = false) {
    if (busy || disabled) return
    setBusy(true)
    setError('')
    setNotice('')
    try {
      await save(next)
      setRows(next)
      setDraft(null)
      setNotice(reordering ? 'Порядок навыков сохранён.' : 'Навыки сохранены.')
    } catch {
      if (reordering) {
        try {
          setRows(skillRows(await reload()))
          setError('Не удалось подтвердить изменение. Показан порядок навыков с сервера.')
        } catch {
          setError('Не удалось проверить порядок навыков на сервере. Показан последний загруженный порядок.')
        }
      } else {
        setError('Не удалось сохранить навыки. Попробуйте ещё раз.')
      }
    } finally {
      setBusy(false)
    }
  }
  function move(from, to) {
    const next = [...rows]
    const [row] = next.splice(from, 1)
    next.splice(to, 0, row)
    return persist(next, true)
  }
  function submit(event) {
    event.preventDefault()
    const { skillId, level } = draft
    return persist(editing ? rows.map(row => row.skillId === skillId ? { ...row, level } : row)
      : [...rows, { skillId, level }])
  }
  return <section className="profile-form profile-skills" aria-labelledby="skills-heading">
    <h2 id="skills-heading">Навыки</h2>
    {rows.length > 0 && <EditableSkills rows={rows} skillName={skillName} busy={busy || disabled}
      editorOpen={Boolean(draft)} editingId={editing ? draft.skillId : null} move={move} edit={row => open({ ...row, mode: 'edit' })} />}
    {!draft && remaining.length > 0 && <button className="account-logout" disabled={disabled}
      type="button" onClick={() => open({ mode: 'add', skillId: '', level: '' })}>Добавить навык</button>}
    {draft && <form onSubmit={submit} aria-label={editing ? 'Изменение навыка' : 'Добавление навыка'}>
      <fieldset className="registration-fields skill-editor" disabled={busy || disabled}>
        {editing ? <strong>{skillName(draft.skillId)}</strong> : <label className="profile-select">Навык
          <select required value={draft.skillId} onChange={event => setDraft({ ...draft, skillId: Number(event.target.value) })}>
            <option value="" disabled>Выберите навык</option>
            {remaining.map(skill => <option key={skill.id} value={skill.id}>{skill.name}</option>)}
          </select>
        </label>}
        <label className="profile-select">Уровень
          <select required value={draft.level} onChange={event => setDraft({ ...draft, level: event.target.value })}>
            <option value="" disabled>Выберите уровень</option>
            {Object.entries(levels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
          </select>
        </label>
        <div className="profile-actions">
          <button type="submit">{busy ? 'Сохраняем…' : editing ? 'Сохранить уровень' : 'Добавить'}</button>
          <button className="account-logout" type="button" onClick={() => open(null)}>Отмена</button>
          {editing && <button className="skill-remove" type="button" onClick={() => persist(rows.filter(row => row.skillId !== draft.skillId))}>Удалить навык</button>}
        </div>
      </fieldset>
    </form>}
    {error && <p role="alert" className="registration-error">{error}</p>}
    {notice && <p role="status">{notice}</p>}
  </section>
}
