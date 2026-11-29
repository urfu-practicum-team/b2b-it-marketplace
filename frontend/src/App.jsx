import { useEffect, useState } from 'react'
import { clearSession, readSession, requestAuth, saveSession } from './auth.js'
import Login from './Login.jsx'
import Registration from './Registration.jsx'

const roleNames = { CUSTOMER: 'Заказчик', EXECUTOR: 'Исполнитель', ADMIN: 'Администратор' }

export default function App() {
  const [session, setSession] = useState(readSession)
  const [path, setPath] = useState(() => window.location.pathname)
  const [now, setNow] = useState(Date.now)
  const [refreshError, setRefreshError] = useState(false)
  const expired = session !== null && now >= session.expiresAt

  useEffect(() => {
    function restorePage(event) {
      if (event.type === 'pageshow' && !event.persisted) return
      setSession(readSession())
      setPath(window.location.pathname)
      setNow(Date.now())
      setRefreshError(false)
    }

    window.addEventListener('pageshow', restorePage)
    window.addEventListener('popstate', restorePage)
    return () => {
      window.removeEventListener('pageshow', restorePage)
      window.removeEventListener('popstate', restorePage)
    }
  }, [])

  useEffect(() => {
    if (!session || expired) return
    const timeout = setTimeout(() => setNow(Date.now()), Math.max(0, session.expiresAt - Date.now()))
    return () => clearTimeout(timeout)
  }, [session, expired, now])

  useEffect(() => {
    if (!expired || refreshError) return
    const controller = new AbortController()

    async function refresh() {
      try {
        const { refreshToken } = session.tokens
        const response = await requestAuth('refresh', { refreshToken }, controller.signal)
        const tokens = response.ok ? await response.json() : null
        if (controller.signal.aborted || readSession()?.tokens.refreshToken !== refreshToken) return

        if (response.status === 401) {
          clearSession()
          setSession(null)
          window.history.replaceState(null, '', '/login')
          setPath('/login')
        } else if (tokens) {
          setSession(saveSession(session.user, tokens))
          setNow(Date.now())
        } else {
          setRefreshError(true)
        }
      } catch {
        if (!controller.signal.aborted) setRefreshError(true)
      }
    }

    refresh()
    return () => controller.abort()
  }, [session, expired, refreshError])

  function login({ user, tokens }) {
    setSession(saveSession(user, tokens))
    setNow(Date.now())
    window.history.replaceState(null, '', '/')
    setPath('/')
  }

  function logout() {
    clearSession()
    setSession(null)
    setRefreshError(false)
    window.history.replaceState(null, '', '/login')
    setPath('/login')
  }

  if (session) {
    return (
      <div className="registration">
        <header className="registration-header"><a href="/">IT Подряд</a></header>
        <main className="registration-main">
          <h1>Личный кабинет</h1>
          <div className="registration-panel registration-fields">
            {expired ? (
              <>
                <p role="status">{refreshError ? 'Не удалось обновить сеанс.' : 'Обновляем сеанс…'}</p>
                {refreshError && <button type="button" onClick={() => setRefreshError(false)}>Повторить</button>}
              </>
            ) : (
              <>
                <h2>{session.user.fullName}</h2>
                <p>{roleNames[session.user.role]}</p>
              </>
            )}
            <button className="account-logout" type="button" onClick={logout}>Выйти</button>
          </div>
        </main>
      </div>
    )
  }

  if (['/login', '/login/'].includes(path)) return <Login onLogin={login} />
  if (['/register', '/register/'].includes(path)) return <Registration />
  return <HealthPage />
}

function HealthPage() {
  const [message, setMessage] = useState('Проверяем состояние сервера…')

  useEffect(() => {
    const controller = new AbortController()

    async function checkHealth() {
      try {
        const response = await fetch('/api/v1/health', { signal: controller.signal })
        if (!response.ok) {
          throw new Error(`HTTP ${response.status}`)
        }

        const { status } = await response.json()
        setMessage(status === 'UP' ? 'Сервер работает (UP)' : 'Сервер сообщил о сбое')
      } catch {
        if (!controller.signal.aborted) {
          setMessage('Не удалось проверить состояние сервера. Обновите страницу, чтобы повторить запрос.')
        }
      }
    }

    checkHealth()
    return () => controller.abort()
  }, [])

  return (
    <main className="health-page">
      <h1>IT Подряд</h1>
      <p role="status">{message}</p>
      <nav className="health-links" aria-label="Аккаунт">
        <a href="/login">Войти</a>
        <a href="/register">Зарегистрироваться</a>
      </nav>
    </main>
  )
}
