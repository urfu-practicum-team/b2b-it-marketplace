import OrderFeed from './OrderFeed.jsx'
import OrderDetails from './OrderDetails.jsx'
import { useEffect, useState } from 'react'
import { clearSession, discardLegacySession, logoutSession, readSession, refreshSession, watchAuthChanges } from './auth.js'
import Login from './Login.jsx'
import Registration from './Registration.jsx'
import ProfilePage from './ProfilePage.jsx'
import AccountHeader from './AccountHeader.jsx'
import ExecutorCatalog from './ExecutorCatalog.jsx'
import OrderPublication, { EditOrder } from './OrderPublication.jsx'
import MyOrders from './MyOrders.jsx'
import MyProposals from './MyProposals.jsx'
import DealList from './DealList.jsx'
import DealPage from './DealPage.jsx'
import DisputeQueue from './DisputeQueue.jsx'
import CommissionSettings from './CommissionSettings.jsx'
import Verification from './Verification.jsx'

const roleNames = { CUSTOMER: 'Заказчик', EXECUTOR: 'Исполнитель', ADMIN: 'Администратор' }

function hasProfile(user) {
  return user?.role === 'CUSTOMER' || user?.role === 'EXECUTOR'
}

export default function App() {
  const [session, setSession] = useState(readSession)
  const [checking, setChecking] = useState(() => !readSession())
  const [attempt, setAttempt] = useState(0)
  const [path, setPath] = useState(() => window.location.pathname)
  const [now, setNow] = useState(Date.now)
  const [refreshError, setRefreshError] = useState(false)
  const [loggingOut, setLoggingOut] = useState(false)
  const [logoutError, setLogoutError] = useState('')
  const [orderNotice, setOrderNotice] = useState(null)
  const expired = session !== null && now >= session.expiresAt
  const ownProfile = /^\/profile\/?$/.test(path)
  const executorId = /^\/executors\/([^/]+)\/?$/.exec(path)?.[1]
  const catalogPath = /^\/executors\/?$/.test(path)
  const showCatalog = catalogPath && session?.user.role === 'CUSTOMER'
  const feedPath = /^\/orders\/?$/.test(path)
  const myProposals = /^\/proposals\/my\/?$/.test(path)
  const myOrders = /^\/orders\/my\/?$/.test(path)
  const editId = /^\/orders\/([^/]+)\/edit\/?$/.exec(path)?.[1]
  const publicationPath = /^\/orders\/new\/?$/.test(path) || myOrders || Boolean(editId)
  const detailId = publicationPath ? null : /^\/orders\/([^/]+)\/?$/.exec(path)?.[1]
  const executorOrdersPath = feedPath || myProposals || Boolean(detailId)
  const showFeed = (executorOrdersPath && session?.user.role === 'EXECUTOR') || (detailId && session?.user.role === 'CUSTOMER')
  const showPublication = publicationPath && session?.user.role === 'CUSTOMER'
  const dealsPath = /^\/deals\/?$/.test(path)
  const dealId = /^\/deals\/([^/]+)\/?$/.exec(path)?.[1]
  const disputesPath = /^\/admin\/disputes\/?$/.test(path)
  const showDisputes = disputesPath && session?.user.role === 'ADMIN'
  const showDeals = ((dealsPath || Boolean(dealId)) && hasProfile(session?.user)) || (dealId && session?.user.role === 'ADMIN')
  const commissionPath = /^\/admin\/commission\/?$/.test(path)
  const showCommission = commissionPath && session?.user.role === 'ADMIN'
  const verificationPath = /^\/verification\/?$/.test(path)
  const moderation = /^\/admin\/verification-requests(?:\/([^/]+))?\/?$/.exec(path)
  const showVerification = (verificationPath && session?.user.role === 'EXECUTOR') || (moderation && session?.user.role === 'ADMIN')
  const protectedPath = executorOrdersPath || ownProfile || Boolean(executorId) || catalogPath || publicationPath
    || dealsPath || Boolean(dealId) || disputesPath || commissionPath || verificationPath || Boolean(moderation)
  const redirectToProfile = hasProfile(session?.user) && !(showFeed || ownProfile || executorId || showCatalog || showPublication || showDeals || showVerification) && !expired

  useEffect(() => {
    if (redirectToProfile) {
      window.history.replaceState(null, '', '/profile')
      setPath('/profile')
    }
  }, [redirectToProfile])

  useEffect(() => {
    discardLegacySession()
    function recheck() {
      setOrderNotice(null)
      clearSession()
      setSession(null)
      setChecking(true)
      setAttempt(n => n + 1)
      setRefreshError(false)
      setLogoutError('')
      setPath(window.location.pathname)
      setNow(Date.now())
    }
    function onPageShow(event) {
      if (event.persisted) {
        recheck()
      }
    }
    function onPopState() {
      setPath(window.location.pathname)
      setNow(Date.now())
    }
    function onOnline() {
      setRefreshError(false)
    }
    const unsubscribe = watchAuthChanges(recheck)
    window.addEventListener('pageshow', onPageShow)
    window.addEventListener('popstate', onPopState)
    window.addEventListener('online', onOnline)
    return () => {
      unsubscribe()
      window.removeEventListener('pageshow', onPageShow)
      window.removeEventListener('popstate', onPopState)
      window.removeEventListener('online', onOnline)
    }
  }, [])

  useEffect(() => {
    if (!session || expired) {
      return
    }
    const timeout = setTimeout(() => setNow(Date.now()), Math.max(0, session.expiresAt - Date.now()))
    return () => clearTimeout(timeout)
  }, [session, expired, now])

  useEffect(() => {
    if ((!checking && !expired) || refreshError || loggingOut || logoutError || !navigator.locks) {
      return
    }
    let ignore = false
    refreshSession().then(result => {
      if (ignore) {
        return
      }
      if (result.ok || result.status === 401) {
        setSession(result.session ?? null)
        setChecking(false)
        setNow(Date.now())
        if (expired && !result.ok && !protectedPath) {
          window.history.replaceState(null, '', '/login')
          setPath('/login')
        }
      } else {
        setRefreshError(true)
      }
    }).catch(() => {
      if (!ignore) {
        setRefreshError(true)
      }
    })
    return () => { ignore = true }
  }, [checking, expired, attempt, refreshError, loggingOut, logoutError, protectedPath])

  function login(updated) {
    setSession(updated)
    setNow(Date.now())
    setRefreshError(false)
    const keepPath = executorId || ((catalogPath || publicationPath || detailId) && updated.user.role === 'CUSTOMER')
      || (executorOrdersPath && updated.user.role === 'EXECUTOR') || ((dealsPath || dealId) && hasProfile(updated.user))
      || ((commissionPath || moderation || disputesPath || dealId) && updated.user.role === 'ADMIN')
      || (verificationPath && updated.user.role === 'EXECUTOR')
    const destination = keepPath ? path : hasProfile(updated.user) ? '/profile' : '/'
    if (destination !== path) {
      window.history.replaceState(null, '', destination)
      setPath(destination)
    }
  }

  async function logout() {
    if (loggingOut) {
      return
    }
    setLoggingOut(true)
    setLogoutError('')
    try {
      const result = await logoutSession()
      if (!result.ok) {
        throw new Error('Logout failed')
      }
      setSession(null)
      setChecking(false)
      setRefreshError(false)
      window.history.replaceState(null, '', '/login')
      setPath('/login')
    } catch {
      setLogoutError('Не удалось завершить сеанс на сервере. Повторите выход.')
    } finally {
      setLoggingOut(false)
    }
  }

  if (checking) {
    return <div className="registration"><main className="login-main registration-panel">
      {!navigator.locks ? <p role="alert">Для входа нужен современный браузер. Откройте сайт через HTTPS или localhost.</p>
        : refreshError ? <>
          <p role="alert">Не удалось проверить сеанс. Проверьте подключение и повторите попытку.</p>
          <button type="button" onClick={() => setRefreshError(false)}>Повторить</button>
        </> : <p role="status">Проверяем сеанс…</p>}
    </main></div>
  }

  if (session) {
    const showProfile = executorId || hasProfile(session.user)
    const OrderScreen = myOrders ? MyOrders : editId ? EditOrder : OrderPublication
    const ExecutorOrderScreen = myProposals ? MyProposals : detailId ? OrderDetails : OrderFeed
    return (
      <div className="registration">
        <AccountHeader user={session.user} path={path} logout={logout} loggingOut={loggingOut} />
        {showPublication ? <OrderScreen key={session.user.id + path} orderId={editId} token={expired ? null : session.tokens.accessToken}
          savedNotice={orderNotice?.userId === session.user.id ? orderNotice : null} consumeNotice={() => setOrderNotice(null)}
          onSaved={saved => {
            setOrderNotice({ ...saved, userId: session.user.id })
            window.history.replaceState(null, '', '/orders/my')
            setPath('/orders/my')
          }}
          refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError} />
          : showFeed ? <ExecutorOrderScreen key={session.user.id + path} orderId={detailId} ownerView={session.user.role === 'CUSTOMER'} token={expired ? null : session.tokens.accessToken}
          refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError} />
          : showCatalog ? <ExecutorCatalog token={expired ? null : session.tokens.accessToken}
          refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError} />
          : showDisputes ? <DisputeQueue key={session.user.id} token={expired ? null : session.tokens.accessToken}
            refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError} />
          : showDeals ? (dealId
            ? <DealPage key={session.user.id + path} dealId={dealId} role={session.user.role} token={expired ? null : session.tokens.accessToken}
              refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError} />
            : <DealList key={session.user.id + path} role={session.user.role} token={expired ? null : session.tokens.accessToken}
              refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError} />)
          : showVerification ? <Verification key={session.user.id + path} token={expired ? null : session.tokens.accessToken}
          user={session.user} requestId={moderation?.[1]} refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError} />
          : showCommission ? <CommissionSettings key={session.user.id + path} token={expired ? null : session.tokens.accessToken}
          refreshError={refreshError} retryRefresh={() => setRefreshError(false)} notice={logoutError} />
          : showProfile ? <ProfilePage key={JSON.stringify([session.user.id, executorId])}
          session={session} executorId={executorId} expired={expired} refreshError={refreshError}
          retryRefresh={() => setRefreshError(false)} notice={logoutError} /> : <main className="registration-main">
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

          </div>
        </main>}
      </div>
    )
  }

  if (protectedPath || ['/login', '/login/'].includes(path)) { return <Login onLogin={login} /> }
  if (['/register', '/register/'].includes(path)) { return <Registration /> }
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
