import { useState } from 'react'
import DeadlinePicker, { earliestDeadline } from './DeadlinePicker.jsx'
import './order-publication.css'

const categories = ['Разработка сайтов', 'Интеграции и автоматизация', 'Данные и аналитика', 'Инфраструктура', 'Тестирование', 'Другое']

const fields = [
  { name: 'title', label: 'Название задания', maxLength: 200 },
  { name: 'description', label: 'Описание задания', multiline: true },
  { name: 'category', label: 'Категория', options: categories },
  { name: 'budget', label: 'Бюджет, ₽', type: 'number', min: '0.01', max: '999999999999.99', step: '0.01' },
  { name: 'deadlineAt', label: 'Срок выполнения' },
  { name: 'acceptanceCriteria', label: 'Условия приёмки', multiline: true, placeholder: 'Как вы проверите готовую работу?' },
]

function validate(data) {
  const errors = {}
  for (const { name } of fields) {
    if (!data[name]) {
      errors[name] = 'Заполните поле.'
    }
  }
  if (data.budget && (!/^\d+(\.\d{1,2})?$/.test(data.budget) || +data.budget <= 0 || +data.budget > 999999999999.99)) {
    errors.budget = 'Введите положительную сумму до 999 999 999 999,99 ₽ с точностью до копейки.'
  }
  if (data.deadlineAt && data.deadlineAt < earliestDeadline()) {
    errors.deadlineAt = 'Выберите будущую дату.'
  }
  return errors
}

export default function OrderPublication({ token, refreshError, retryRefresh, notice }) {
  const [values, setValues] = useState({})
  const [errors, setErrors] = useState({})
  const [message, setMessage] = useState('')
  const [published, setPublished] = useState(false)
  const [sending, setSending] = useState(false)

  async function submit(event) {
    event.preventDefault()
    if (sending || !token) {
      return
    }
    const data = Object.fromEntries(fields.map(({ name }) => [name, (values[name] ?? '').trim()]))
    const invalid = validate(data)
    setErrors(invalid)
    setMessage('')
    if (Object.keys(invalid).length) {
      event.currentTarget.elements.namedItem(Object.keys(invalid)[0])?.focus()
      return
    }
    setSending(true)
    try {
      const { budget, ...details } = data
      const response = await fetch('/api/v1/orders', {
        method: 'POST',
        headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
        body: JSON.stringify({ ...details, budgetMin: Number(budget), budgetMax: Number(budget) }),
      })
      if (response.status === 400) {
        const problem = await response.json().catch(() => null)
        const fieldErrors = {}
        for (const { field, message } of problem?.details ?? []) {
          fieldErrors[field === 'budgetMin' || field === 'budgetMax' ? 'budget' : field] = message
        }
        setErrors(fieldErrors)
        setMessage('Сервер отклонил данные. Проверьте сумму, срок и обязательные поля.')
        return
      }
      if (!response.ok) {
        throw new Error('Publication failed')
      }
      setPublished(true)
    } catch {
      setMessage('Не удалось подтвердить публикацию. Задание могло быть опубликовано.')
    } finally {
      setSending(false)
    }
  }

  if (published) {
    return <main className="registration-success publication-success">
      {notice && <p role="alert">{notice}</p>}
      <div role="status">
        <h1 tabIndex={-1} ref={focusConfirmation}>Задание опубликовано</h1>
        <p>{values.title}</p>
      </div>
      <a className="profile-link" href="/profile">В профиль</a>
    </main>
  }

  return <main className="registration-main order-publication">
    <aside className="registration-intro">
      <h1>Новое задание</h1>
      <p>Опишите результат и условия, по которым примете работу. Все поля обязательны.</p>
    </aside>
    <section className="registration-panel" aria-label="Параметры задания">
      {notice && <p role="alert">{notice}</p>}
      <form onSubmit={submit} noValidate className="registration-fields">
        <fieldset disabled={sending} className="order-fields">
          {fields.map(({ name, label, multiline, options, ...input }) => {
            function update(value) {
              setValues({ ...values, [name]: value })
              setErrors({ ...errors, [name]: undefined })
            }
            const props = {
              id: name, name, required: true, value: values[name] ?? '',
              'aria-invalid': Boolean(errors[name]), 'aria-describedby': errors[name] ? name + '-error' : undefined,
              onChange: event => update(event.target.value),
              ...input,
            }
            return <div key={name} className={'registration-field order-' + name}>
              <label htmlFor={name} id={name + '-label'}>{label}</label>
              {name === 'deadlineAt' ? <DeadlinePicker id={name} value={props.value} onSelect={update} error={errors[name]} />
                : options ? <select {...props}><option value="">Выберите категорию</option>
                {options.map(option => <option key={option}>{option}</option>)}
              </select> : multiline ? <textarea {...props} rows="3" /> : <input {...props} />}
              {errors[name] && <span id={name + '-error'} className="registration-error">{errors[name]}</span>}
            </div>
          })}
        </fieldset>
        {message && <p role="alert" className="registration-error">{message}</p>}
        {refreshError && <p role="alert">Не удалось обновить сеанс. <button type="button" onClick={retryRefresh}>Повторить вход в сеанс</button></p>}
        <button type="submit" disabled={sending || !token}>{sending ? 'Публикуем…' : 'Опубликовать задание'}</button>
      </form>
    </section>
  </main>
}

function focusConfirmation(heading) {
  heading?.focus()
}
