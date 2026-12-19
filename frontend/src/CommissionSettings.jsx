import { useState } from 'react'
import { percent, formatDateTime, send } from './deals.js'
import useOrderResource from './useOrderResource.js'

export default function CommissionSettings({ token, notice, refreshError, retryRefresh }) {
  const [attempt, setAttempt] = useState(0)
  const [saved, setSaved] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const result = useOrderResource('/commission/current', token, attempt)
  const current = saved ?? (token && result?.data)

  async function save(event) {
    event.preventDefault()
    if (busy || !token) {
      return
    }
    const field = event.currentTarget.elements.ratePercent
    const rate = Number(field.value.trim().replace(',', '.'))
    if (!field.value.trim() || !Number.isFinite(rate) || rate < 10 || rate > 15) {
      setError('Введите ставку от 10 до 15 %.')
      field.focus()
      return
    }
    setBusy(true)
    setError('')
    try {
      const response = await send(token, '/admin/commission', 'PUT', { ratePercent: rate })
      if (response.ok) {
        setSaved(response.data)
      } else {
        setError(response.data.code === 'COMMISSION_OUT_OF_RANGE' ? 'Ставка должна быть от 10 до 15 % с точностью до сотых.'
          : 'Не удалось сохранить ставку. Повторите попытку.')
      }
    } catch {
      setError('Не удалось сохранить ставку. Проверьте подключение и повторите попытку.')
    } finally {
      setBusy(false)
    }
  }

  return <main className="orders-main">
    <header className="orders-header"><h1>Комиссия платформы</h1></header>
    <section className="registration-panel proposal-panel" aria-label="Ставка комиссии">
      {notice && <p role="alert">{notice}</p>}
      {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
        : result?.error && !current ? <p role="alert">Не удалось загрузить ставку. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
        : !current ? <p role="status">Загружаем ставку…</p>
        : <>
          <p>Сейчас действует ставка <strong>{percent.format(current.ratePercent)} %</strong>. Изменена {formatDateTime(current.updatedAt)}.
            Новая ставка применяется к сделкам, созданным после сохранения; существующие сделки не меняются.</p>
          <form className="order-fields" onSubmit={save} noValidate>
            <div className="registration-field">
              <label htmlFor="commission-rate">Новая ставка, %</label>
              <input id="commission-rate" name="ratePercent" type="text" inputMode="decimal" key={current.updatedAt}
                defaultValue={String(current.ratePercent).replace('.', ',')} aria-invalid={error ? true : undefined}
                aria-describedby="commission-rate-hint" />
              <small id="commission-rate-hint">От 10 до 15 %, не больше двух знаков после запятой.</small>
            </div>
            {error && <p className="registration-error" role="alert">{error}</p>}
            {saved && !error && <p role="status">Ставка комиссии обновлена.</p>}
            <button type="submit" disabled={busy}>{busy ? 'Сохраняем…' : 'Сохранить ставку'}</button>
          </form>
        </>}
    </section>
  </main>
}
