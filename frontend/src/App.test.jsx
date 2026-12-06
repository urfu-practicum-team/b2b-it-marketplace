// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { mockAuthServer } from './__tests__/mockAuthServer.js'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it.each([
  ['UP', 'Сервер работает (UP)'],
  ['DOWN', 'Сервер сообщил о сбое'],
])('показывает состояние сервера %s', async (status, message) => {
  const request = vi.fn().mockResolvedValue(Response.json({ status }))
  mockAuthServer(request)
  render(<App />)

  expect(screen.getByRole('status').textContent).toBe('Проверяем сеанс…')
  expect(await screen.findByText(message)).toBe(screen.getByRole('status'))
  expect(request).toHaveBeenCalledWith('/api/v1/health', { signal: expect.any(AbortSignal) })
})

it.each([
  ['ошибке HTTP', () => Promise.resolve(new Response(null, { status: 503 }))],
  ['сетевой ошибке', () => Promise.reject(new TypeError('Failed to fetch'))],
])('предлагает повторить запрос при %s', async (_, request) => {
  mockAuthServer(request)
  render(<App />)

  expect(await screen.findByText(/Обновите страницу, чтобы повторить запрос/))
    .toBe(screen.getByRole('status'))
})

it('отменяет незавершённый запрос при закрытии страницы', async () => {
  const request = vi.fn(() => new Promise(() => {}))
  mockAuthServer(request)
  const { unmount } = render(<App />)
  await waitFor(() => expect(request).toHaveBeenCalledWith('/api/v1/health', { signal: expect.any(AbortSignal) }))
  const [, { signal }] = request.mock.calls[0]

  expect(signal.aborted).toBe(false)
  unmount()
  expect(signal.aborted).toBe(true)
})
