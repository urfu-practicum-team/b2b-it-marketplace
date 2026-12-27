// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { mockAuthServer } from './__tests__/mockAuthServer.js'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it('после проверки сеанса показывает гостю главную страницу', async () => {
  mockAuthServer(vi.fn())
  render(<App />)

  expect(screen.getByRole('status').textContent).toBe('Проверяем сеанс…')
  await screen.findByRole('heading', { name: 'От задания до безопасной оплаты' })
  expect(screen.getByRole('link', { name: 'Войти' }).pathname).toBe('/login')
  expect(screen.getByRole('link', { name: 'Регистрация' }).pathname).toBe('/register')
  expect(screen.getByRole('link', { name: 'Разместить задание' }).pathname).toBe('/orders/new')
  expect(screen.getByRole('link', { name: 'Найти проект' }).pathname).toBe('/orders')
  const link = screen.getByRole('link', { name: 'Как работает безопасная сделка' })
  expect(document.querySelector(link.hash).contains(
    screen.getByRole('heading', { name: 'Защищаем интересы обеих сторон' })
  )).toBe(true)
})
