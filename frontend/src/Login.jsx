import { useState } from 'react'
import { requestAuth } from './auth.js'
import './registration.css'

export default function Login({ onLogin, notice }) {
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  async function login(event) {
    event.preventDefault()
    if (submitting) return

    const fields = Object.fromEntries(new FormData(event.currentTarget))
    setSubmitting(true)
    setError('')

    try {
      const response = await requestAuth('login', fields)
      if (response.ok) {
        if (!onLogin(await response.json())) {
          setError('Браузер не разрешает сохранить сеанс. Разрешите хранение данных сайта и повторите вход.')
        }
        return
      }
      if (response.status === 401) {
        setError('Неверный email или пароль.')
      } else if (response.status === 403) {
        setError('Учётная запись заблокирована.')
      } else {
        setError('Не удалось войти. Попробуйте ещё раз.')
      }
    } catch {
      setError('Не удалось связаться с сервером. Попробуйте ещё раз.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="registration">
      <header className="registration-header"><a href="/">IT Подряд</a></header>
      <main className="login-main">
        <div className="registration-panel login-panel">
          <h1>Вход</h1>
          {notice && <p className="registration-error" role="alert">{notice}</p>}
          <form onSubmit={login} aria-label="Вход" aria-busy={submitting}>
            <fieldset className="registration-fields" disabled={submitting}>
              <div className="registration-field">
                <label htmlFor="login-email">Email</label>
                <input id="login-email" name="email" type="email" autoComplete="username" required maxLength={255} />
              </div>
              <div className="registration-field">
                <label htmlFor="login-password">Пароль</label>
                <input id="login-password" name="password" type="password" autoComplete="current-password" required />
              </div>
              {error && <p className="registration-error" role="alert">{error}</p>}
              <button type="submit">{submitting ? 'Входим…' : 'Войти'}</button>
            </fieldset>
          </form>
          <p className="login-signup">Нет аккаунта? <a href="/register">Зарегистрироваться</a></p>
        </div>
      </main>
    </div>
  )
}
