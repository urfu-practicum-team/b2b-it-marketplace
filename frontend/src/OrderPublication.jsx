import { useState } from 'react'
import DeadlinePicker, { earliestDeadline } from './DeadlinePicker.jsx'
import OrderSkills from './OrderSkills.jsx'
import OrderSelect from './OrderSelect.jsx'
import useOrderResource from './useOrderResource.js'
import './order-publication.css'

const categories = ['Разработка сайтов', 'Интеграции и автоматизация', 'Данные и аналитика', 'Инфраструктура', 'Тестирование', 'Другое']

const baseFields = [
  { name: 'title', label: 'Название задания', maxLength: 200 },
  { name: 'description', label: 'Описание задания', multiline: true },
  { name: 'category', label: 'Категория', options: categories },
  { name: 'budget', label: 'Бюджет, ₽', type: 'number', min: '0.01', max: '999999999999.99', step: '0.01' },
  { name: 'deadlineAt', label: 'Срок выполнения' },
  { name: 'acceptanceCriteria', label: 'Условия приёмки', multiline: true, placeholder: 'Как вы проверите готовую работу?' },
]

const budgetPattern = /^\d+(\.\d{1,2})?$/

function validate(data, fields) {
  const errors = {}
  for (const { name, required = true } of fields) {
    if (required && !data[name]) {
      errors[name] = 'Заполните поле.'
    }
  }
  for (const name of ['budget', 'budgetMax']) {
    if (data[name] && (!budgetPattern.test(data[name]) || +data[name] <= 0 || +data[name] > 999999999999.99)) {
      errors[name] = 'Введите положительную сумму до 999 999 999 999,99 ₽ с точностью до копейки.'
    }
  }
  if (data.budgetMax && +data.budgetMax < +data.budget) {
    errors.budgetMax = 'Верхняя граница бюджета ниже нижней.'
  }
  if (data.deadlineAt && data.deadlineAt < earliestDeadline()) {
    errors.deadlineAt = 'Выберите будущую дату.'
  }
  return errors
}

export function EditOrder({ orderId, ...props }) {
  const [attempt, setAttempt] = useState(0)
  const result = useOrderResource('/orders/my/' + orderId, props.token, attempt)
  if (result?.data?.canEdit) {
    return <OrderPublication initial={result.data} {...props} />
  }
  return <main className="registration-success">
    <h1>Редактирование задания</h1>
    {props.notice && <p role="alert">{props.notice}</p>}
    {props.refreshError && <p role="alert">Не удалось обновить сеанс. <button type="button" onClick={props.retryRefresh}>Повторить</button></p>}
    {result?.data ? <p>Это задание больше нельзя редактировать.</p>
      : result?.error === '404' || result?.error === '403' ? <p>Задание недоступно.</p>
      : result?.error ? <p role="alert">Не удалось загрузить задание. <button type="button" onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
      : <p role="status">Загружаем задание…</p>}
    <a className="profile-link" href="/orders/my">Мои задания</a>
  </main>
}

export default function OrderPublication({ token, refreshError, retryRefresh, notice, initial, onSaved }) {
  const ranged = Boolean(initial && initial.budgetMax !== initial.budgetMin)
  const fields = ranged ? baseFields.flatMap(field => field.name === 'budget'
    ? [{ ...field, label: 'Бюджет от, ₽' }, { ...field, name: 'budgetMax', label: 'Бюджет до, ₽', required: false }] : [field]) : baseFields
  const [values, setValues] = useState(() => initial ? { ...initial,
    budget: String(initial.budgetMin ?? ''), budgetMax: String(initial.budgetMax ?? '') } : {})
  const [selected, setSelected] = useState(initial?.skills ?? [])
  const [errors, setErrors] = useState({})
  const [message, setMessage] = useState('')
  const [unavailable, setUnavailable] = useState(false)
  const [sending, setSending] = useState(false)

  async function submit(event) {
    event.preventDefault()
    if (sending || !token) {
      return
    }
    const data = Object.fromEntries(fields.map(({ name }) => [name, (values[name] ?? '').trim()]))
    const invalid = validate(data, fields)
    setErrors(invalid)
    setMessage('')
    if (Object.keys(invalid).length) {
      event.currentTarget.elements.namedItem(Object.keys(invalid)[0])?.focus()
      return
    }
    setSending(true)
    try {
      const { budget, budgetMax, ...details } = data
      const response = await fetch(initial ? '/api/v1/orders/' + initial.id : '/api/v1/orders', {
        method: initial ? 'PUT' : 'POST',
        headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
        body: JSON.stringify({ ...details, budgetMin: Number(budget), budgetMax: ranged ? (budgetMax ? Number(budgetMax) : null) : Number(budget),
          skillIds: selected.map(skill => skill.id), ndaRequired: initial?.ndaRequired ?? false }),
      })
      if (response.status === 400) {
        const problem = await response.json().catch(() => null)
        const fieldErrors = {}
        for (const { field, message } of problem?.details ?? []) {
          fieldErrors[field === 'budgetMin' || (!ranged && field === 'budgetMax') ? 'budget' : field] = message
        }
        setErrors(fieldErrors)
        setMessage('Сервер отклонил данные. Проверьте сумму, срок и обязательные поля.')
        return
      }
      if (initial && [403, 404, 409].includes(response.status)) {
        setUnavailable(true)
        setMessage('Задание больше недоступно для редактирования.')
        return
      }
      if (!response.ok) {
        throw new Error('Publication failed')
      }
      const saved = await response.json()
      onSaved({ id: saved.id, text: initial ? 'Изменения сохранены' : 'Только что опубликовано' })
    } catch {
      setMessage(initial ? 'Не удалось подтвердить сохранение. Проверьте задание в списке.' : 'Не удалось подтвердить публикацию. Задание могло быть опубликовано.')
    } finally {
      setSending(false)
    }
  }

  return <main className="registration-main order-publication">
    <aside className="registration-intro">
      <h1>{initial ? 'Редактирование задания' : 'Новое задание'}</h1>
      <p>Опишите результат и условия, по которым примете работу.</p>
      <a className="profile-link" href="/orders/my">Мои задания</a>
    </aside>
    <section className="registration-panel" aria-label="Параметры задания">
      {notice && <p role="alert">{notice}</p>}
      <form onSubmit={submit} noValidate className="registration-fields">
        <fieldset disabled={sending || unavailable} className="order-fields">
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
                : options ? <OrderSelect id={name} value={props.value} onChange={update} required error={errors[name]}
                  placeholder="Выберите категорию" options={(initial?.category && !options.includes(initial.category)
                    ? [initial.category, ...options] : options).map(label => ({ value: label, label }))} />
                : multiline ? <textarea {...props} rows="3" /> : <input {...props} />}
              {errors[name] && <span id={name + '-error'} className="registration-error">{errors[name]}</span>}
            </div>
          })}
          <OrderSkills token={token} selected={selected} onChange={setSelected} error={errors.skillIds} />
        </fieldset>
        {message && <p role="alert" className="registration-error">{message}</p>}
        {refreshError && <p role="alert">Не удалось обновить сеанс. <button type="button" onClick={retryRefresh}>Повторить вход в сеанс</button></p>}
        <button type="submit" disabled={sending || unavailable || !token}>{sending ? 'Сохраняем…' : initial ? 'Сохранить изменения' : 'Опубликовать задание'}</button>
      </form>
    </section>
  </main>
}
