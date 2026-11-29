const sessionKey = 'marketplace.session'

export function requestAuth(operation, body, signal) {
  return fetch(`/api/v1/auth/${operation}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    signal,
  })
}

export function readSession() {
  const saved = sessionStorage.getItem(sessionKey)
  if (saved === null) return null
  try {
    const session = JSON.parse(saved)
    if (session?.user?.id && session.tokens?.accessToken && session.tokens?.refreshToken &&
        Number.isFinite(session.expiresAt)) {
      return session
    }
  } catch {
    // A partially written or invalid session must not grant access.
  }
  clearSession()
  return null
}

export function saveSession(user, tokens) {
  const session = { user, tokens, expiresAt: Date.now() + tokens.expiresIn * 1000 }
  sessionStorage.setItem(sessionKey, JSON.stringify(session))
  return session
}

export function clearSession() {
  sessionStorage.removeItem(sessionKey)
}
