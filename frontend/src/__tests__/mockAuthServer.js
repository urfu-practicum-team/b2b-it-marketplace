import { vi } from 'vitest'

export function mockAuthServer(handler, refresh = () => new Response(null, { status: 401 })) {
  document.cookie = 'XSRF-TOKEN=; Max-Age=0; Path=/'
  let active = Promise.resolve()
  const lock = vi.fn((_name, job) => {
    const next = active.then(job)
    active = next.catch(() => {})
    return next
  })
  vi.stubGlobal('navigator', Object.create(navigator, { locks: { value: { request: lock } } }))
  const fetch = vi.fn(async (path, options) => {
    if (path === '/api/v1/auth/csrf') {
      document.cookie = 'XSRF-TOKEN=csrf-test; Path=/'
      return new Response(null, { status: 204 })
    }
    if (path === '/api/v1/auth/refresh') {
      return refresh(path, options)
    }
    return handler(path, options)
  })
  vi.stubGlobal('fetch', fetch)
  return { fetch, lock }
}
