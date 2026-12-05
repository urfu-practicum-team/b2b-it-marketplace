let session = null
let pendingRefresh = null
let channel = null
const channelName = 'marketplace.auth'
const lockName = 'marketplace.auth.cookie'

export function readSession() {
  return session
}

export function saveSession(user, { accessToken, expiresIn }) {
  if (!user?.id || !accessToken || !Number.isFinite(expiresIn)) {
    throw new Error('Invalid session response')
  }
  session = { user, tokens: { accessToken, expiresIn }, expiresAt: Date.now() + expiresIn * 1000 }
  return session
}

export function clearSession() {
  session = null
}

export function discardLegacySession() {
  try {
    window.sessionStorage.removeItem('marketplace.session')
  } catch {
    // The browser may disable Web Storage. Cookie authentication still works.
  }
}

export function watchAuthChanges(listener) {
  if (!window.BroadcastChannel) {
    return () => {}
  }
  const subscription = new window.BroadcastChannel(channelName)
  channel = subscription
  subscription.onmessage = ({ data }) => {
    if (data === 'signed-out' || data === 'signed-in') {
      clearSession()
      listener(data)
    }
  }
  return () => {
    subscription.close()
    if (channel === subscription) {
      channel = null
    }
  }
}

function csrfCookie() {
  const pair = document.cookie.split('; ').find(cookie => cookie.startsWith('XSRF-TOKEN='))
  return pair ? decodeURIComponent(pair.slice('XSRF-TOKEN='.length)) : ''
}

async function csrfToken() {
  const token = csrfCookie()
  if (token) {
    return token
  }
  const response = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin', cache: 'no-store' })
  const created = csrfCookie()
  if (!response.ok || !created) {
    throw new Error('CSRF cookie unavailable')
  }
  return created
}

// All operations that replace or clear the shared refresh cookie use the same origin lock.
async function requestAuth(operation, body) {
  return navigator.locks.request(lockName, async () => {
    const headers = { 'X-XSRF-TOKEN': await csrfToken() }
    const options = { method: 'POST', credentials: 'same-origin', headers }
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json'
      options.body = JSON.stringify(body)
    }
    const response = await fetch('/api/v1/auth/' + operation, options)
    if (!response.ok) {
      if (operation === 'refresh' && response.status === 401) {
        clearSession()
      }
      return { status: response.status, ok: false }
    }
    if (operation === 'logout') {
      clearSession()
      channel?.postMessage('signed-out')
    } else {
      const account = await response.json()
      saveSession(account.user, account.tokens)
      if (operation !== 'refresh') {
        channel?.postMessage('signed-in')
      }
    }
    return { status: response.status, ok: true, session }
  })
}

export function authenticate(operation, fields) {
  return requestAuth(operation, fields)
}

export function logoutSession() {
  return requestAuth('logout')
}

export function refreshSession() {
  if (!pendingRefresh) {
    pendingRefresh = requestAuth('refresh').finally(() => { pendingRefresh = null })
  }
  return pendingRefresh
}
