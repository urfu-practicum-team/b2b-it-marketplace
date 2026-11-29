// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { readSession, saveSession } from './auth.js'

const user = { id: 'user-id', fullName: 'Анна Смирнова', role: 'EXECUTOR' }
const tokens = { accessToken: 'access', refreshToken: 'refresh', expiresIn: 900 }

afterEach(() => {
  cleanup()
  sessionStorage.clear()
  window.history.replaceState(null, '', '/')
  vi.unstubAllGlobals()
})

function submitLogin() {
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'anna@example.test' } })
  fireEvent.change(screen.getByLabelText('Пароль'), { target: { value: 'password' } })
  fireEvent.click(screen.getByRole('button', { name: 'Войти' }))
}

it('сохраняет вход после перезагрузки и проверяет сеанс при восстановлении из истории', async () => {
  window.history.replaceState(null, '', '/login')
  const request = vi.fn().mockResolvedValue(Response.json({ user, tokens }))
  vi.stubGlobal('fetch', request)
  const login = render(<App />)

  submitLogin()
  expect(await screen.findByRole('heading', { name: user.fullName })).toBeTruthy()
  expect(screen.getByText('Исполнитель')).toBeTruthy()
  expect(request).toHaveBeenCalledWith('/api/v1/auth/login', expect.objectContaining({
    body: JSON.stringify({ email: 'anna@example.test', password: 'password' }),
  }))
  expect(readSession()).toMatchObject({ user, tokens })

  login.unmount()
  render(<App />)
  expect(screen.getByRole('heading', { name: user.fullName })).toBeTruthy()

  fireEvent.click(screen.getByRole('button', { name: 'Выйти' }))
  expect(readSession()).toBeNull()
  expect(screen.getByRole('heading', { name: 'Вход' })).toBeTruthy()

  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ status: 'UP' })))
  window.history.replaceState(null, '', '/')
  await act(async () => {
    window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true }))
  })
  expect(screen.queryByRole('heading', { name: 'Личный кабинет' })).toBeNull()
})

it.each([
  [401, 'Неверный email или пароль.'],
  [403, 'Учётная запись заблокирована.'],
])('показывает ошибку входа %s и не создаёт сеанс', async (status, message) => {
  window.history.replaceState(null, '', '/login')
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status })))
  render(<App />)

  submitLogin()
  expect((await screen.findByRole('alert')).textContent).toBe(message)
  expect(screen.getByLabelText('Email').value).toBe('anna@example.test')
  expect(readSession()).toBeNull()
})

it('обновляет истёкшую пару при восстановлении сеанса', async () => {
  saveSession(user, { ...tokens, expiresIn: 0 })
  const refreshed = { ...tokens, accessToken: 'new-access', refreshToken: 'new-refresh' }
  const request = vi.fn().mockResolvedValue(Response.json(refreshed))
  vi.stubGlobal('fetch', request)
  render(<App />)

  expect(await screen.findByRole('heading', { name: user.fullName })).toBeTruthy()
  expect(request).toHaveBeenCalledWith('/api/v1/auth/refresh', expect.objectContaining({
    body: JSON.stringify({ refreshToken: tokens.refreshToken }),
  }))
  expect(readSession()).toMatchObject({ user, tokens: refreshed })
})

it('возвращает на экран входа при отклонении refresh-токена', async () => {
  saveSession(user, { ...tokens, expiresIn: 0 })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 401 })))
  render(<App />)

  expect(await screen.findByRole('heading', { name: 'Вход' })).toBeTruthy()
  expect(readSession()).toBeNull()
})
