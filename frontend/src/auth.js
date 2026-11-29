const sessionKey = 'marketplace.session'
const pendingRefreshes = new Map()

export function requestAuth(operation, body) {
  return fetch(`/api/v1/auth/${operation}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
}

export function refreshSession(refreshToken) {
  if (!pendingRefreshes.has(refreshToken)) {
    const request = requestAuth('refresh', { refreshToken })
      .then(async response => ({
        status: response.status,
        tokens: response.ok ? await response.json() : null,
      }))
      .finally(() => pendingRefreshes.delete(refreshToken))
    pendingRefreshes.set(refreshToken, request)
  }
  return pendingRefreshes.get(refreshToken)
}

export function readSession() {
  try {
    const saved = sessionStorage.getItem(sessionKey)
    if (saved === null) return null
    const session = JSON.parse(saved)
    if (session?.user?.id && session.tokens?.accessToken && session.tokens?.refreshToken &&
        Number.isFinite(session.expiresAt)) {
      return session
    }
  } catch {
    return null
  }
  return null
}

export function saveSession(user, tokens) {
  const session = { user, tokens, expiresAt: Date.now() + tokens.expiresIn * 1000 }
  try {
    sessionStorage.setItem(sessionKey, JSON.stringify(session))
    return { session, saved: true }
  } catch {
    return { session, saved: false }
  }
}

export function clearSession() {
  try {
    sessionStorage.removeItem(sessionKey)
    return true
  } catch {
    try {
      sessionStorage.setItem(sessionKey, 'null')
      return true
    } catch {
      return false
    }
  }
}
