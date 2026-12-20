// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { saveSession, clearSession } from './auth.js'

const skills = [{ id: 1, name: 'Java' }, { id: 2, name: 'SQL' }, { id: 3, name: 'React' }]
const order = { id: 'my-order', title: 'Интеграция', description: 'Подключить магазин', category: 'Legacy',
  deadlineAt: '2099-01-01', budgetMin: 125, budgetMax: 350, ndaRequired: true, acceptanceCriteria: 'Проверить выгрузку',
  skills: [skills[1]], status: 'PUBLISHED', canEdit: true, canCancel: true }

function open(path) {
  saveSession({ id: 'customer', role: 'CUSTOMER', fullName: 'Ирина' }, { accessToken: 'access', expiresIn: 900 })
  window.history.replaceState(null, '', path)
  render(<App />)
}

beforeEach(() => {
  // jsdom provides the dialog element but does not implement its top-layer methods.
  Object.defineProperties(HTMLDialogElement.prototype, {
    showModal: { configurable: true, value() { this.open = true } },
    close: { configurable: true, value() { this.open = false } },
  })
})

it('показывает владельцу условия каждого отклика и ссылки на исполнителей', async () => {
  const offers = [
    { id: 'one', coverLetter: 'Сначала настрою стенд.', price: 125.5, durationDays: 2, executor: { userId: 'ann', displayName: 'Анна' } },
    { id: 'two', coverLetter: 'Начну с проверки API.', price: 180, durationDays: 3, executor: { userId: 'ivan', displayName: 'Иван' } },
  ]
  vi.stubGlobal('fetch', vi.fn(async url => Response.json(url.endsWith('/proposals') ? offers : order)))
  open('/orders/my-order')
  for (const offer of offers) {
    const link = await screen.findByRole('link', { name: offer.executor.displayName })
    expect(link.getAttribute('href')).toBe('/executors/' + offer.executor.userId)
    const card = within(link.closest('article'))
    expect(card.getByText(offer.coverLetter)).toBeTruthy()
    expect(card.getByText(new RegExp(String(offer.price).replace('.', ',')))).toBeTruthy()
    expect(card.getByText(offer.durationDays + ' дня')).toBeTruthy()
  }
})

it('показывает число откликов первым действием и пустое состояние из ответа со списком', async () => {
  const items = [{ ...order, proposalsCount: 2 }, { ...order, id: 'empty', title: 'Проверка', proposalsCount: 0 }]
  const request = vi.fn(async () => Response.json({ items, page: 0, totalPages: 1 }))
  vi.stubGlobal('fetch', request)
  open('/orders/my')
  const link = await screen.findByRole('link', { name: 'Посмотреть отклики (2)' })
  expect(link.parentElement.firstElementChild).toBe(link)
  expect(link.pathname).toBe('/orders/my-order')
  expect(screen.getByText('Пока нет откликов')).toBeTruthy()
  expect(request).toHaveBeenCalledTimes(1)
})

it('у задания со сделкой ведёт в сделку вместо откликов', async () => {
  const items = [{ ...order, status: 'COMPLETED', proposalsCount: 1, dealId: 'deal-1' },
    { ...order, id: 'open', title: 'Открытое', proposalsCount: 1, dealId: null }]
  vi.stubGlobal('fetch', vi.fn(async () => Response.json({ items, page: 0, totalPages: 1 })))
  open('/orders/my')
  const link = await screen.findByRole('link', { name: 'Перейти к сделке' })
  expect(link.pathname).toBe('/deals/deal-1')
  expect(screen.getAllByRole('link', { name: /Посмотреть отклики/ })).toHaveLength(1)
  expect(screen.getByRole('link', { name: 'Посмотреть отклики (1)' }).pathname).toBe('/orders/open')
})

afterEach(() => {
  cleanup()
  clearSession()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  window.history.replaceState(null, '', '/')
})

it('открывает список владельца, запрашивает подтверждение и оставляет снятое задание в списке', async () => {
  let current = order
  const request = vi.fn(async (url, options) => {
    expect(options.headers.Authorization).toBe('Bearer access')
    if (url === '/api/v1/orders/my-order/cancel') {
      expect(options.method).toBe('POST')
      current = { ...order, status: 'CANCELLED', canEdit: false, canCancel: false }
      return Response.json(current)
    }
    expect(url).toBe('/api/v1/orders/my?page=0')
    return Response.json({ items: [current], totalItems: 1, totalPages: 1 })
  })
  vi.stubGlobal('fetch', request)
  open('/orders/my')
  expect(await screen.findByText('Интеграция')).toBeTruthy()
  expect(screen.getByText('Опубликовано', { selector: 'span' })).toBeTruthy()
  expect(screen.getByRole('link', { name: 'Редактировать' }).pathname).toBe('/orders/my-order/edit')
  const cancel = screen.getByRole('button', { name: 'Снять с публикации' })
  fireEvent.click(cancel)
  expect(request).toHaveBeenCalledTimes(1)
  let dialog = screen.getByRole('alertdialog')
  expect(document.activeElement).toBe(within(dialog).getByRole('button', { name: 'Оставить опубликованным' }))
  const modalStatesAtFocus = []
  cancel.addEventListener('focus', () => modalStatesAtFocus.push(dialog.open))
  fireEvent.click(within(dialog).getByRole('button', { name: 'Оставить опубликованным' }))
  expect(document.activeElement).toBe(cancel)
  fireEvent.click(cancel)
  dialog = screen.getByRole('alertdialog')
  fireEvent(dialog, new Event('cancel', { bubbles: false, cancelable: true }))
  expect(screen.queryByRole('alertdialog')).toBeNull()
  expect(document.activeElement).toBe(cancel)
  expect(modalStatesAtFocus).toEqual([false, false])
  fireEvent.click(cancel)
  dialog = screen.getByRole('alertdialog')
  fireEvent.click(within(dialog).getByRole('button', { name: 'Снять с публикации' }))
  expect(await screen.findByText('Отменено', { selector: 'span' })).toBeTruthy()
  expect(screen.getByText('Интеграция')).toBeTruthy()
  expect(screen.queryByRole('link', { name: 'Редактировать' })).toBeNull()
  expect(screen.queryByRole('button', { name: 'Снять с публикации' })).toBeNull()
})

it('редактирует прежнее задание, сохраняет диапазон бюджета и NDA и отправляет выбранные навыки', async () => {
  const request = vi.fn(async (url, options) => {
    if (url === '/api/v1/orders/my/my-order') {
      return Response.json(order)
    }
    if (url === '/api/v1/skills') {
      return Response.json(skills)
    }
    if (url === '/api/v1/orders/my?focusId=my-order') {
      return Response.json({ items: [{ ...order, id: 'another-order', title: 'Новое название' },
        { ...order, title: 'Новое название' }], page: 1, totalItems: 22, totalPages: 2 })
    }
    if (url.startsWith('/api/v1/orders/my?')) {
      return Response.json({ items: [order], totalItems: 1, totalPages: 1 })
    }
    expect(url).toBe('/api/v1/orders/my-order')
    expect(options.method).toBe('PUT')
    expect(JSON.parse(options.body)).toEqual({ title: 'Новое название', description: order.description, budgetMin: 125, budgetMax: 350,
      ndaRequired: true, category: 'Legacy', skillIds: [1, 3], deadlineAt: order.deadlineAt, acceptanceCriteria: order.acceptanceCriteria })
    return Response.json(order)
  })
  vi.stubGlobal('fetch', request)
  open('/orders/my-order/edit')
  const title = await screen.findByLabelText('Название задания')
  expect(title.value).toBe('Интеграция')
  expect(screen.getByRole('combobox', { name: 'Категория' }).textContent).toBe('Legacy')
  expect(screen.getByLabelText('Бюджет до, ₽').value).toBe('350')
  fireEvent.change(title, { target: { value: 'Новое название' } })
  fireEvent.click(screen.getByText('Выбрать навыки'))
  const sql = await screen.findByRole('checkbox', { name: 'SQL' })
  expect(sql.checked).toBe(true)
  fireEvent.click(sql)
  fireEvent.click(screen.getByRole('checkbox', { name: 'Java' }))
  fireEvent.click(screen.getByRole('checkbox', { name: 'React' }))
  fireEvent.click(screen.getByText('Сохранить изменения'))
  const saved = await screen.findByText('Изменения сохранены')
  expect(window.location.pathname).toBe('/orders/my')
  expect(screen.getByText('2 из 2')).toBeTruthy()
  const rows = screen.getAllByRole('article')
  expect(within(rows[0]).queryByText('Изменения сохранены')).toBeNull()
  expect(rows[1].contains(saved)).toBe(true)
  expect(document.activeElement).toBe(within(rows[1]).getByRole('heading', { name: 'Новое название' }))
  expect(within(rows[1]).getByRole('link', { name: 'Редактировать' }).pathname).toBe('/orders/my-order/edit')
  fireEvent.click(screen.getByText('Назад'))
  await screen.findByText('Интеграция')
  expect(request.mock.calls.at(-1)[0]).toBe('/api/v1/orders/my?page=0')
  cleanup()
  render(<App />)
  await screen.findByRole('link', { name: 'Редактировать' })
  expect(screen.queryByText('Изменения сохранены')).toBeNull()
})

it('после отказа в снятии показывает ту же страницу опубликованных заданий', async () => {
  let listPath = ''
  vi.stubGlobal('fetch', async url => {
    if (url.endsWith('/cancel')) {
      return new Response(null, { status: 409 })
    }
    listPath = url
    return Response.json({ items: [order], totalItems: 21, totalPages: 2 })
  })
  open('/orders/my')
  fireEvent.click(screen.getByRole('combobox', { name: 'Статус' }))
  fireEvent.click(screen.getByRole('option', { name: 'Опубликовано' }))
  fireEvent.click(await screen.findByText('Вперёд'))
  await screen.findByText('2 из 2')
  fireEvent.click(await screen.findByRole('button', { name: 'Снять с публикации' }))
  fireEvent.click(within(screen.getByRole('alertdialog')).getByRole('button', { name: 'Снять с публикации' }))
  await screen.findByText('Состояние задания изменилось. Список обновлён.')
  await screen.findByText('Интеграция')
  expect(listPath).toBe('/api/v1/orders/my?page=1&status=PUBLISHED')
})

it('позволяет сохранить выбранные навыки при ошибке и пустом справочнике', async () => {
  const fetchSkills = vi.fn().mockResolvedValueOnce(new Response(null, { status: 503 })).mockResolvedValueOnce(Response.json([]))
  vi.stubGlobal('fetch', async (url, options) => {
    if (url.startsWith('/api/v1/orders/my/')) {
      return Response.json(order)
    }
    if (url === '/api/v1/skills') {
      return fetchSkills()
    }
    if (url.startsWith('/api/v1/orders/my?')) {
      return Response.json({ items: [order], totalItems: 1, totalPages: 1 })
    }
    expect(JSON.parse(options.body).skillIds).toEqual([2])
    return Response.json(order)
  })
  open('/orders/my-order/edit')
  fireEvent.click(await screen.findByText('Выбрать навыки'))
  const error = await screen.findByRole('alert')
  fireEvent.click(within(error).getByRole('button', { name: 'Повторить' }))
  expect(await screen.findByText('Справочник навыков пуст.')).toBeTruthy()
  fireEvent.click(screen.getByText('Сохранить изменения'))
  expect(await screen.findByText('Изменения сохранены')).toBeTruthy()
})
