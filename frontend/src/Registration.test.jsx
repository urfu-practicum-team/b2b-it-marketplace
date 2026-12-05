// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { clearSession, readSession } from './auth.js'
import { mockAuthServer } from './__tests__/mockAuthServer.js'

afterEach(() => {
  cleanup()
  clearSession()
  vi.unstubAllGlobals()
  window.history.replaceState(null, '', '/')
})

function registered(role) {
  return Response.json({
    user: { id: 'account-id', role, fullName: 'Анна Смирнова' },
    tokens: { accessToken: 'access-token', expiresIn: 900 },
  }, { status: 201 })
}

async function openRegistration(request) {
  mockAuthServer(request)
  window.history.replaceState(null, '', '/register')
  render(<App />)
  await screen.findByRole('heading', { name: 'Регистрация' })
}

function fillForm(role) {
  fireEvent.change(screen.getByLabelText('Имя'), { target: { value: 'Анна Смирнова' } })
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'anna@example.test' } })
  fireEvent.change(screen.getByLabelText('Пароль'), { target: { value: 'password123' } })
  if (role === 'Заказчик') fireEvent.click(screen.getByRole('radio', { name: /Заказчик/ }))
}

it.each([
  ['Заказчик', 'CUSTOMER'],
  ['Исполнитель', 'EXECUTOR'],
])('регистрирует участника с ролью %s', async (role, value) => {
  const request = vi.fn().mockResolvedValue(registered(value))
  await openRegistration(request)
  expect(screen.getAllByRole('radio')[0].value).toBe('EXECUTOR')
  expect(screen.getAllByRole('radio')[0].checked).toBe(true)
  fillForm(role)

  fireEvent.click(screen.getByRole('button', { name: 'Создать аккаунт' }))

  expect(await screen.findByText('Аккаунт создан')).toBeTruthy()
  expect(request).toHaveBeenCalledWith('/api/v1/auth/register', {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': 'csrf-test' },
    body: expect.any(String),
  })
  expect(JSON.parse(request.mock.calls[0][1].body)).toEqual({
    fullName: 'Анна Смирнова',
    email: 'anna@example.test',
    password: 'password123',
    role: value,
  })
  expect(await screen.findByText('Аккаунт создан')).toBeTruthy()
  expect(screen.getByText('anna@example.test')).toBeTruthy()
  expect(screen.getByText(role)).toBeTruthy()
  expect(screen.getByRole('link', { name: 'Перейти в профиль' }).getAttribute('href')).toBe('/profile')
  expect(readSession().tokens.accessToken).toBe('access-token')
  expect(sessionStorage.getItem('marketplace.session')).toBeNull()
  expect(screen.getByRole('link', { name: 'IT Подряд' }).getAttribute('href')).toBe('/')
  expect(screen.queryByLabelText('Пароль')).toBeNull()
})

it('сохраняет заполненную форму при конфликте и позволяет исправить email', async () => {
  const request = vi.fn()
    .mockResolvedValueOnce(new Response(null, { status: 409 }))
    .mockResolvedValueOnce(registered('EXECUTOR'))
  await openRegistration(request)
  fillForm('Исполнитель')

  fireEvent.click(screen.getByRole('button', { name: 'Создать аккаунт' }))

  const error = await screen.findByRole('alert')
  const email = screen.getByLabelText('Email')
  expect(error.textContent).toBe('Этот email уже зарегистрирован.')
  expect(email.getAttribute('aria-invalid')).toBe('true')
  expect(email.getAttribute('aria-describedby')).toBe(error.id)
  expect(email.value).toBe('anna@example.test')
  expect(screen.getByLabelText('Имя').value).toBe('Анна Смирнова')
  expect(screen.getByLabelText('Пароль').value).toBe('password123')
  expect(screen.getByRole('radio', { name: /Исполнитель/ }).checked).toBe(true)

  fireEvent.change(email, { target: { value: 'anna.new@example.test' } })
  expect(screen.queryByRole('alert')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Создать аккаунт' }))
  expect(await screen.findByText('Аккаунт создан')).toBeTruthy()
})

it.each([
  [() => Promise.resolve(new Response(null, { status: 400 })), 'Проверьте данные и попробуйте ещё раз.'],
  [() => Promise.resolve(new Response(null, { status: 500 })), 'Не удалось создать аккаунт. Попробуйте ещё раз.'],
  [() => Promise.reject(new TypeError()), 'Не удалось связаться с сервером. Попробуйте ещё раз.'],
])('сохраняет форму, когда отправка завершается ошибкой', async (request, message) => {
  await openRegistration(request)
  fillForm('Заказчик')
  fireEvent.click(screen.getByRole('button', { name: 'Создать аккаунт' }))

  expect((await screen.findByRole('alert')).textContent).toBe(message)
  expect(screen.getByLabelText('Пароль').value).toBe('password123')
  expect(screen.getByRole('button', { name: 'Создать аккаунт' }).disabled).toBe(false)
})

it('отключает отправку, пока запрос выполняется', async () => {
  const request = vi.fn().mockImplementation(() => new Promise(() => {}))
  await openRegistration(request)
  fillForm('Заказчик')

  fireEvent.click(screen.getByRole('button', { name: 'Создать аккаунт' }))
  const button = screen.getByRole('button', { name: 'Создаём аккаунт…' })
  expect(button.matches(':disabled')).toBe(true)
  fireEvent.click(button)
  await vi.waitFor(() => expect(request).toHaveBeenCalledTimes(1))
})
