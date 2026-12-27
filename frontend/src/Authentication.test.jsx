// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { StrictMode } from 'react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { clearSession, readSession, saveSession } from './auth.js'
import { mockAuthServer } from './__tests__/mockAuthServer.js'

const user = { id: 'user-id', fullName: 'Анна Смирнова', role: 'EXECUTOR' }
const tokens = { accessToken: 'access', expiresIn: 900 }

afterEach(() => {
  cleanup()
  clearSession()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  sessionStorage.clear()
  window.history.replaceState(null, '', '/')
})

async function submitLogin() {
  await screen.findByRole('heading', { name: 'Вход' })
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'anna@example.test' } })
  fireEvent.change(screen.getByLabelText('Пароль'), { target: { value: 'password' } })
  fireEvent.click(screen.getByRole('button', { name: 'Войти' }))
}

function withProfile(auth) {
  return (path, options) => {
    if (path === '/api/v1/skills') {
      return Response.json([])
    }
    if (path === '/api/v1/executors/me') {
      return Response.json({ displayName: user.fullName, skills: [] })
    }
    return auth(path, options)
  }
}

it('восстанавливает вход через cookie после полной перезагрузки и завершает его на сервере', async () => {
  window.history.replaceState(null, '', '/login')
  sessionStorage.setItem('marketplace.session', JSON.stringify({ tokens: { refreshToken: 'obsolete' } }))
  let signedIn = false
  const { fetch, lock } = mockAuthServer(withProfile(path => {
    signedIn = path.endsWith('/login')
    return signedIn ? Response.json({ user, tokens }) : new Response(null, { status: 204 })
  }), () => signedIn ? Response.json({ user, tokens }) : new Response(null, { status: 401 }))
  const login = render(<App />)
  await submitLogin()
  expect((await screen.findByLabelText('Отображаемое имя')).value).toBe(user.fullName)
  expect(window.location.pathname).toBe('/profile')
  expect(fetch).toHaveBeenCalledWith('/api/v1/auth/login', expect.objectContaining({
    body: JSON.stringify({ email: 'anna@example.test', password: 'password' }),
    headers: { 'X-XSRF-TOKEN': 'csrf-test', 'Content-Type': 'application/json' },
    credentials: 'same-origin',
  }))
  expect(sessionStorage.getItem('marketplace.session')).toBeNull()
  expect(readSession()).toMatchObject({ user, tokens })

  login.unmount()
  clearSession()
  render(<App />)
  expect(screen.queryByRole('heading', { name: 'Вход' })).toBeNull()
  expect((await screen.findByLabelText('Отображаемое имя')).value).toBe(user.fullName)
  fireEvent.click(screen.getByRole('button', { name: /Меню аккаунта/ }))
  fireEvent.click(screen.getByRole('button', { name: 'Выйти' }))
  expect(await screen.findByRole('heading', { name: 'Вход' })).toBeTruthy()
  expect(fetch).toHaveBeenLastCalledWith('/api/v1/auth/logout', {
    method: 'POST', credentials: 'same-origin', headers: { 'X-XSRF-TOKEN': 'csrf-test' },
  })
  expect(readSession()).toBeNull()
  expect(lock.mock.calls.map(([name]) => name)).toEqual(Array(4).fill('marketplace.auth.cookie'))
  window.history.replaceState(null, '', '/profile')
  await act(async () => window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true })))
  expect(await screen.findByRole('heading', { name: 'Вход' })).toBeTruthy()
  expect(screen.queryByRole('heading', { name: 'Мой профиль' })).toBeNull()
})

it.each([
  ['CUSTOMER', '/profile', 'Мой профиль'],
  ['ADMIN', '/', 'Личный кабинет'],
])('направляет пользователя %s после обычного входа на %s', async (role, destination, heading) => {
  window.history.replaceState(null, '', '/login')
  mockAuthServer(path => path.endsWith('/auth/login')
    ? Response.json({ user: { ...user, role }, tokens }) : Response.json({ company: null }))
  render(<App />)
  await submitLogin()
  expect(await screen.findByRole('heading', { name: heading })).toBeTruthy()
  expect(window.location.pathname).toBe(destination)
})

it.each([
  [401, 'Неверный email или пароль.'],
  [403, 'Учётная запись заблокирована.'],
])('показывает ошибку входа %s и не создаёт сеанс', async (status, message) => {
  window.history.replaceState(null, '', '/login')
  mockAuthServer(() => new Response(null, { status }))
  render(<App />)
  await submitLogin()
  expect((await screen.findByRole('alert')).textContent).toBe(message)
  expect(screen.getByLabelText('Email').value).toBe('anna@example.test')
  expect(readSession()).toBeNull()
})

it('обновляет истёкший access token единственным защищённым запросом в StrictMode', async () => {
  saveSession(user, { ...tokens, expiresIn: 0 })
  const refreshed = { ...tokens, accessToken: 'new-access' }
  const refresh = vi.fn(() => Response.json({ user, tokens: refreshed }))
  mockAuthServer(withProfile(() => {}), refresh)
  render(<StrictMode><App /></StrictMode>)
  expect((await screen.findByLabelText('Отображаемое имя')).value).toBe(user.fullName)
  expect(window.location.pathname).toBe('/profile')
  expect(refresh).toHaveBeenCalledTimes(1)
  expect(refresh).toHaveBeenCalledWith('/api/v1/auth/refresh', {
    method: 'POST', headers: { 'X-XSRF-TOKEN': 'csrf-test' }, credentials: 'same-origin',
  })
  expect(readSession()).toMatchObject({ user, tokens: refreshed })
})

it('возвращает на экран входа при недействительной refresh cookie', async () => {
  saveSession(user, { ...tokens, expiresIn: 0 })
  mockAuthServer(withProfile(() => {}))
  render(<App />)
  expect(await screen.findByRole('heading', { name: 'Вход' })).toBeTruthy()
  expect(readSession()).toBeNull()
})

it.each([['/', 'От задания до безопасной оплаты'], ['/register', 'Регистрация'], ['/login', 'Вход']])(
  'открывает публичную страницу %s при запрете sessionStorage', async (path, heading) => {
    window.history.replaceState(null, '', path)
    vi.spyOn(window, 'sessionStorage', 'get').mockImplementation(() => { throw new DOMException('Denied', 'SecurityError') })
    mockAuthServer(() => Response.json({ status: 'UP' }))
    render(<App />)
    expect(await screen.findByRole('heading', { name: heading })).toBeTruthy()
  })

it('восстанавливает исходный URL после временной ошибки bootstrap', async () => {
  window.history.replaceState(null, '', '/executors/123?source=search#portfolio')
  const refresh = vi.fn().mockRejectedValueOnce(new TypeError('network')).mockResolvedValueOnce(Response.json({ user, tokens }))
  mockAuthServer(() => Response.json({ displayName: 'Павел', skills: [] }), refresh)
  render(<App />)
  expect((await screen.findByRole('alert')).textContent).toMatch(/проверить сеанс/)
  expect(screen.queryByLabelText('Пароль')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  expect(await screen.findByRole('heading', { name: 'Профиль исполнителя' })).toBeTruthy()
  expect(window.location.href).toMatch(/\/executors\/123\?source=search#portfolio$/)
})

it('остаётся в профиле при ошибке выхода и повторяет выход с запрещённым Web Storage', async () => {
  saveSession(user, tokens)
  for (const method of ['removeItem', 'setItem']) {
    vi.spyOn(Storage.prototype, method).mockImplementation(() => { throw new DOMException('Denied', 'SecurityError') })
  }
  mockAuthServer(withProfile(vi.fn()
    .mockResolvedValueOnce(new Response(null, { status: 503 }))
    .mockResolvedValueOnce(new Response(null, { status: 204 }))))
  render(<App />)
  fireEvent.click(screen.getByRole('button', { name: /Меню аккаунта/ }))
  fireEvent.click(screen.getByRole('button', { name: 'Выйти' }))
  expect((await screen.findByRole('alert')).textContent).toMatch(/Не удалось завершить сеанс на сервере/)
  expect(readSession()).toMatchObject({ user, tokens })
  fireEvent.click(screen.getByRole('button', { name: 'Выйти' }))
  expect(await screen.findByRole('heading', { name: 'Вход' })).toBeTruthy()
  expect(readSession()).toBeNull()
})

it('применяет смену аккаунта и выход из соседней вкладки, подтверждая cookie', async () => {
  let receiver
  class Channel {
    constructor() { receiver = this }
    close() {}
  }
  vi.stubGlobal('BroadcastChannel', Channel)
  const other = { ...user, id: 'second', role: 'ADMIN', fullName: 'Другой пользователь' }
  saveSession(user, tokens)
  const refresh = vi.fn().mockResolvedValueOnce(Response.json({ user: other, tokens }))
    .mockResolvedValueOnce(new Response(null, { status: 401 }))
  mockAuthServer(withProfile(() => {}), refresh)
  render(<App />)
  await screen.findByLabelText('Отображаемое имя')
  await act(async () => receiver.onmessage({ data: 'signed-in' }))
  expect(await screen.findByRole('heading', { name: other.fullName })).toBeTruthy()
  expect(readSession().user.id).toBe(other.id)
  await act(async () => receiver.onmessage({ data: 'signed-out' }))
  expect(await screen.findByRole('heading', { name: 'Вход' })).toBeTruthy()
  expect(readSession()).toBeNull()
})
