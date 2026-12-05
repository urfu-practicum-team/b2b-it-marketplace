import { useEffect, useRef, useState } from 'react'
import { clearSession, readSession, refreshSession, requestAuth, saveSession } from './auth.js'
import Login from './Login.jsx'
import Registration from './Registration.jsx'
import ProfilePage from './ProfilePage.jsx'
import AccountHeader from './AccountHeader.jsx'
import ExecutorCatalog from './ExecutorCatalog.jsx'

const roleNames = { CUSTOMER: 'Заказчик', EXECUTOR: 'Исполнитель', ADMIN: 'Администратор' }
const storageError = 'Браузер не сохранил обновлённый сеанс. После перезагрузки может потребоваться повторный вход.'
const removeError = 'Браузер не удалил данные сеанса. При необходимости очистите данные сайта.'

function hasProfile(user) {
  return user?.role === 'CUSTOMER' || user?.role === 'EXECUTOR'
}

export default function App() {
  const [session, setSession] = useState(() => window.history.state?.discardSession ? null : readSession())
  const [path, setPath] = useState(() => window.location.pathname)
  const [now, setNow] = useState(Date.now)
  const [refreshError, setRefreshError] = useState(false)
  const [loggingOut, setLoggingOut] = useState(false)
  const [logoutError, setLogoutError] = useState('')
  const [notice, setNotice] = useState('')
  const ignoreSavedSession = useRef(false)
  const expired = session !== null && now >= session.expiresAt
  const ownProfile = /^\/profile\/?$/.test(path)
  const executorId = /^\/executors\/([^/]+)\/?$/.exec(path)?.[1]
  const catalogPath = /^\/executors\/?$/.test(path)
  const showCatalog = catalogPath && session?.user.role === 'CUSTOMER'
  const profilePath = ownProfile || Boolean(executorId) || (catalogPath && (!session || showCatalog))
  const redirectToProfile = hasProfile(session?.user) && !profilePath && !expired

  useEffect(() => {
    if (redirectToProfile) {
      window.history.replaceState(window.history.state, '', '/profile')
      setPath('/profile')
    }
  }, [redirectToProfile])

  useEffect(() => {
    function restorePage(event) {
      if (event.type === 'pageshow' && !event.persisted) return
      if (!ignoreSavedSession.current && !window.history.state?.discardSession) setSession(readSession())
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
    if (!expired || refreshError || loggingOut || logoutError) return
    let ignore = false

    async function refresh() {
      try {
        const { refreshToken } = session.tokens
        const { status, tokens } = await refreshSession(refreshToken)
        if (ignore) return

        if (status === 401) {
          ignoreSavedSession.current = !clearSession()
          setNotice(ignoreSavedSession.current ? removeError : '')
          setSession(null)
          if (!profilePath) {
            window.history.replaceState({ discardSession: ignoreSavedSession.current }, '', '/login')
            setPath('/login')
          } else {
            window.history.replaceState({ discardSession: ignoreSavedSession.current }, '')
          }
        } else if (tokens) {
          const updated = saveSession(session.user, tokens)
          ignoreSavedSession.current = !updated.saved
          setNotice(updated.saved ? '' : storageError)
          setSession(updated.session)
          setNow(Date.now())
        } else {
          setRefreshError(true)
        }
      } catch {
        if (!ignore) setRefreshError(true)
      }
    }

    refresh()
    return () => { ignore = true }
  }, [session, expired, refreshError, loggingOut, logoutError, profilePath])

  function login({ user, tokens }) {
    const updated = saveSession(user, tokens)
    if (!updated.saved) {
      void requestAuth('logout', { refreshToken: tokens.refreshToken }).catch(() => {})
      return false
    }
    ignoreSavedSession.current = false
    setNotice('')
    setSession(updated.session)
    setNow(Date.now())
    const destination = executorId || (catalogPath && user.role === 'CUSTOMER') ? path : hasProfile(user) ? '/profile' : '/'
    window.history.replaceState(null, '', destination)
    setPath(destination)
    return true
  }

  async function logout() {
    if (loggingOut) return
    setLoggingOut(true)
    setLogoutError('')
    try {
      const response = await requestAuth('logout', { refreshToken: session.tokens.refreshToken })
      if (!response.ok) throw new Error(`HTTP ${response.status}`)

      ignoreSavedSession.current = !clearSession()
      setNotice(ignoreSavedSession.current ? removeError : '')
      setSession(null)
      setRefreshError(false)
      window.history.replaceState({ discardSession: ignoreSavedSession.current }, '', '/login')
      setPath('/login')
    } catch {
      setLogoutError('Не удалось завершить сеанс на сервере. Повторите выход.')
    } finally {
      setLoggingOut(false)
    }
  }

  if (session) {
    const showProfile = executorId || hasProfile(session.user)
    return (
      <div className="registration">
        <AccountHeader user={session.user} path={path} logout={logout} loggingOut={loggingOut} />
        {showCatalog ? <ExecutorCatalog token={expired ? null : session.tokens.accessToken}
          refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError || notice} />
          : showProfile ? <ProfilePage key={JSON.stringify([session.user.id, executorId])}
          session={session} executorId={executorId} expired={expired} refreshError={refreshError}
          retryRefresh={() => setRefreshError(false)} notice={logoutError || notice} /> : <main className="registration-main">
          <h1>Личный кабинет</h1>
          <div className="registration-panel registration-fields">
            {logoutError ? (
              <p className="registration-error" role="alert">{logoutError}</p>
            ) : expired ? (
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
            {notice && <p className="registration-error" role="alert">{notice}</p>}
          </div>
        </main>}
      </div>
    )
  }

  if (profilePath || ['/login', '/login/'].includes(path)) return <Login onLogin={login} notice={notice} />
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
