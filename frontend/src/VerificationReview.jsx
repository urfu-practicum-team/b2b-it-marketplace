import { useState } from 'react'
import Portfolio, { Download } from './Portfolio.jsx'
import OrderSelect from './OrderSelect.jsx'
import { send } from './deals.js'

const criteria = {
  passport: 'Паспорт читается, ФИО совпадает с данными заявителя',
  inn: 'ИНН принадлежит заявителю',
  portfolio: 'Есть содержательная работа по специализации',
}
const options = [
  { value: 'PASSED', label: 'Да' },
  { value: 'FAILED', label: 'Нет' },
]

export default function VerificationReview({ request, token, onDecision }) {
  const { executor, inn, passportFile, innFile, portfolio, status, autoChecks } = request
  const [checks, setChecks] = useState({})
  const [reason, setReason] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const pending = status === 'PENDING'
  const complete = Object.keys(criteria).every(name => ['PASSED', 'FAILED'].includes(checks[name]))
  const reject = Object.values(checks).includes('FAILED')

  async function submit(event) {
    event.preventDefault()
    if (!token || busy || !complete || !pending) {
      return
    }
    if (reject && reason.trim().length < 5) {
      setError('Опишите причину отказа хотя бы в пяти символах.')
      event.currentTarget.elements.reason.focus()
      return
    }
    setBusy(true)
    setError('')
    try {
      const path = '/admin/verification-requests/' + request.id + (reject ? '/reject' : '/approve')
      const result = await send(token, path, 'POST', reject ? { checks, reason: reason.trim() } : { checks })
      if (result.ok) {
        onDecision(result.data)
      } else if (result.status === 409) {
        setError('Заявку уже рассмотрели. Обновите страницу, чтобы увидеть решение.')
      } else {
        setError(result.status === 400 && result.data.message || 'Не удалось сохранить решение. Проверьте данные.')
      }
    } catch {
      setError('Не удалось подтвердить решение. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <>
    <div>
      <h2>{executor.fullName}</h2>
      {executor.headline && <p>{executor.headline}</p>}
      <a className="profile-link" href={'/executors/' + executor.id}>Профиль исполнителя</a>
    </div>
    <div>
      <strong>Паспорт</strong>
      <Download file={passportFile} token={token} />
      <strong>ИНН {inn}</strong>
      <p>{autoChecks?.innChecksum ? 'Контрольная сумма верна.' : 'Контрольная сумма не подтверждена.'}</p>
      {innFile ? <Download file={innFile} token={token} /> : <p>Документ ИНН не приложен.</p>}
    </div>
    {pending && <Portfolio initialItems={portfolio} token={token} editable={false} />}
    <form onSubmit={submit} noValidate>
      <fieldset className="registration-fields" disabled={busy || !token}>
        <h2>{pending ? 'Результаты проверки' : status === 'APPROVED' ? 'Проверен' : 'Отклонён'}</h2>
        {pending && Object.entries(criteria).map(([name, label]) => <div key={name} className="registration-field">
          <label id={name + '-label'} htmlFor={name}>{label}</label>
          <OrderSelect id={name} value={checks[name] ?? ''} options={options} placeholder="Выберите ответ" required
            disabled={busy || !token} onChange={value => {
              setChecks(current => ({ ...current, [name]: value }))
              setError('')
            }} />
        </div>)}
        {pending && reject && <div className="order-fields">
          <div className="registration-field">
            <label htmlFor="reason">Причина отказа</label>
            <textarea name="reason" id="reason" required rows="3" value={reason} onChange={event => setReason(event.target.value)} />
            <small>Исполнитель увидит это объяснение.</small>
          </div>
        </div>}
        {error && <p className="registration-error" role="alert">{error}</p>}
        {pending ? <button type="submit" disabled={!complete}>
          {busy ? 'Сохраняем…' : reject ? 'Отклонить заявку' : 'Подтвердить заявку'}
        </button> : <div role="status">
          {request.rejectReason && <p>Причина отказа — {request.rejectReason}</p>}
          <p>Решение доступно исполнителю.</p>
        </div>}
      </fieldset>
    </form>
  </>
}
