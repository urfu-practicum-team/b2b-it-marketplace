// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { clearSession, saveSession } from './auth.js'

const queue = '/admin/verification-requests'
const portfolio = [{ id: 'work', title: 'Календарь', files: [] }]
const profile = { verificationStatus: 'NOT_VERIFIED', portfolio }
const pending = {
  id: 'request', executor: { id: 'worker', fullName: 'Анна Иванова', headline: 'Разработчик' },
  inn: '500100732259', passportFile: { id: 'scan', originalName: 'passport.pdf' }, portfolio,
  submittedAt: '2026-12-19T10:00:00Z', status: 'PENDING', autoChecks: { innChecksum: true, portfolioCount: 1 },
}
const passed = { passport: 'PASSED', inn: 'PASSED', portfolio: 'PASSED' }
const approved = { ...pending, status: 'APPROVED', reviewedAt: '2026-12-19T10:04:00Z' }
const rejected = { ...approved, status: 'REJECTED', rejectReason: 'Паспорт не читается' }

function open(path, routes, role = path.startsWith('/admin') ? 'ADMIN' : 'EXECUTOR') {
  const calls = []
  vi.stubGlobal('fetch', vi.fn(async (url, options) => {
    const key = (options.method ?? 'GET') + ' ' + url.slice('/api/v1'.length)
    calls.push({ key, options })
    const route = routes[key]
    return typeof route === 'function' ? route(options) : Response.json(route ?? {}, { status: route ? 200 : 404 })
  }))
  window.history.replaceState(null, '', path)
  saveSession({ id: role, fullName: 'Анна Иванова', role }, { accessToken: 'access', expiresIn: 900 })
  render(<App />)
  return calls
}

afterEach(() => {
  cleanup()
  clearSession()
  vi.unstubAllGlobals()
  vi.useRealTimers()
  window.history.replaceState(null, '', '/')
})

function select(label, value) {
  fireEvent.click(screen.getByRole('combobox', { name: label }))
  fireEvent.click(screen.getByRole('option', { name: value }))
}

function attach(label, name) {
  fireEvent.change(screen.getByLabelText(label), { target: { files: [new File(['test'], name, { type: 'application/pdf' })] } })
}

it('перечисляет все недостающие данные и не отправляет неполную заявку', async () => {
  const calls = open('/verification', { 'GET /verification-requests/me': [], 'GET /executors/me': { portfolio: [] } })
  await screen.findByText(/Добавьте хотя бы одну работу/)
  fireEvent.click(screen.getByText('Отправить заявку'))
  expect(screen.getByRole('alert').textContent).toMatch(/паспорт.*ИНН.*портфолио/)
  expect(calls.some(({ key }) => key.startsWith('POST'))).toBe(false)
})

it('принимает паспорт без документа ИНН и автоматически показывает решение', async () => {
  let history = []
  const calls = open('/verification', {
    'GET /verification-requests/me': () => Response.json(history),
    'GET /executors/me': profile,
    'POST /files': pending.passportFile,
    'POST /verification-requests': pending,
  })
  await screen.findByText('Календарь')
  vi.useFakeTimers()
  attach('Скан паспорта', 'passport.pdf')
  fireEvent.change(screen.getByLabelText('ИНН'), { target: { value: pending.inn } })
  await act(async () => fireEvent.click(screen.getByText('Отправить заявку')))
  expect(screen.getByText('На проверке')).toBeTruthy()
  expect(screen.queryByText('Отправить заявку')).toBeNull()
  const upload = calls.find(({ key }) => key === 'POST /files').options
  expect(upload.body.get('purpose')).toBe('PASSPORT')
  expect(upload.headers.Authorization).toBe('Bearer access')
  expect(JSON.parse(calls.at(-1).options.body)).toEqual({ inn: pending.inn, passportFileId: 'scan' })
  history = [approved]
  await act(async () => vi.advanceTimersByTimeAsync(5000))
  expect(screen.getByText('Проверен')).toBeTruthy()
  expect(screen.getByText('Перейти к заданиям').getAttribute('href')).toBe('/orders')
})

it('после отказа сохраняет выбранные документы при ошибке и повторно использует загруженные файлы', async () => {
  let valid = false
  const calls = open('/verification', {
    'GET /verification-requests/me': [rejected],
    'GET /executors/me': profile,
    'POST /files': ({ body }) => Response.json({ id: body.get('purpose') }),
    'POST /verification-requests': () => valid ? Response.json(pending)
      : Response.json({ message: 'Контрольная сумма неверна.' }, { status: 400 }),
  })
  await screen.findByText('Календарь')
  expect(screen.getByText(/Паспорт не читается/)).toBeTruthy()
  attach('Скан паспорта', 'new.pdf')
  attach(/Документ ИНН/, 'inn.pdf')
  fireEvent.change(screen.getByLabelText('ИНН'), { target: { value: '111111111111' } })
  fireEvent.click(screen.getByText('Отправить заявку'))
  expect((await screen.findByRole('alert')).textContent).toContain('Контрольная сумма')
  valid = true
  fireEvent.change(screen.getByLabelText('ИНН'), { target: { value: pending.inn } })
  fireEvent.click(screen.getByText('Отправить заявку'))
  expect(await screen.findByText(/Предыдущие заявки/)).toBeTruthy()
  expect(calls.filter(({ key }) => key === 'POST /files')).toHaveLength(2)
  expect(JSON.parse(calls.at(-1).options.body)).toEqual({ inn: pending.inn, passportFileId: 'PASSPORT', innFileId: 'INN_DOC' })
})

it('показывает предупреждение, просрочку и историю по фильтру', async () => {
  vi.useFakeTimers()
  vi.setSystemTime(new Date('2026-12-19T10:04:59Z'))
  await act(async () => {
    open(queue, {
      ['GET ' + queue + '?status=PENDING&page=0&size=20']: { items: [pending], totalPages: 1 },
      ['GET ' + queue + '?status=APPROVED&page=0&size=20']: { items: [approved], totalPages: 1 },
    })
  })
  expect(screen.getByText('Ожидание 4:59').className).toBe('urgent')
  expect(screen.getByText('Рассмотреть заявку').getAttribute('href')).toBe(queue + '/request')
  await act(async () => vi.advanceTimersByTimeAsync(2000))
  expect(screen.getByText(/Срок превышен/)).toBeTruthy()
  fireEvent.click(screen.getByRole('combobox', { name: 'Статус' }))
  await act(async () => fireEvent.click(screen.getByRole('option', { name: 'Проверен' })))
  expect(screen.getByText('Посмотреть решение')).toBeTruthy()
})

it.each([true, false])('сохраняет три проверки и требует объяснение при отказе (одобрение %s)', async approve => {
  const path = queue + '/request'
  const calls = open(path, {
    ['GET ' + path]: pending,
    ['POST ' + path + (approve ? '/approve' : '/reject')]: approve ? approved : rejected,
  })
  await screen.findByText('Календарь')
  expect(screen.getByText('Подтвердить заявку').disabled).toBe(true)
  expect(screen.getByRole('button', { name: 'Скачать passport.pdf' })).toBeTruthy()
  select(/Паспорт читается/, approve ? 'Да' : 'Нет')
  select(/ИНН принадлежит/, 'Да')
  select(/Есть содержательная/, 'Да')
  const submit = screen.getByText(approve ? 'Подтвердить заявку' : 'Отклонить заявку')
  if (!approve) {
    fireEvent.click(submit)
    expect(screen.getByRole('alert').textContent).toContain('причину отказа')
    expect(calls.length).toBe(1)
    fireEvent.change(screen.getByLabelText('Причина отказа'), { target: { value: rejected.rejectReason } })
  }
  fireEvent.click(submit)
  expect(await screen.findByText('Решение доступно исполнителю.')).toBeTruthy()
  expect(JSON.parse(calls.at(-1).options.body)).toEqual(approve ? { checks: passed } : { checks: { ...passed, passport: 'FAILED' }, reason: rejected.rejectReason })
  expect(screen.queryByRole('combobox')).toBeNull()
})

it('не выводит документы и переход к верификации заказчику в публичном профиле', async () => {
  open('/executors/worker', { 'GET /executors/worker': { ...profile, displayName: 'Анна', verificationStatus: 'VERIFIED' } }, 'CUSTOMER')
  expect(await screen.findByText('Проверен')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: /Меню аккаунта/ }))
  expect(within(screen.getByRole('navigation')).queryByText(/Верификация/)).toBeNull()
  expect(screen.queryByText(/Паспорт|ИНН/)).toBeNull()
})
