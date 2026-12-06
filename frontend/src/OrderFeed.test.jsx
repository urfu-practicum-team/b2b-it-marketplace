// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { clearSession, saveSession } from './auth.js'

function openFeed(path = '/orders') {
  saveSession({ id: 'performer', role: 'EXECUTOR', fullName: 'Ирина' }, { accessToken: 'access', expiresIn: 900 })
  window.history.replaceState(null, '', path)
  render(<App />)
}

afterEach(() => {
  cleanup()
  clearSession()
  vi.unstubAllGlobals()
  window.history.replaceState(null, '', '/')
})

it('показывает исполнителю условия задания и следующую страницу ленты', async () => {
  vi.stubGlobal('fetch', vi.fn(async (url, options) => {
    expect(options.headers.Authorization).toBe('Bearer access')
    const title = { '/api/v1/orders?page=0': 'Подключить склад', '/api/v1/orders?page=1': 'Проверить интеграцию' }[url]
    return Response.json({ totalPages: 2, totalItems: 21, items: [{
      id: title, title, description: 'Синхронизация остатков', category: 'Интеграции и автоматизация',
      budgetMin: 15000, budgetMax: null, deadlineAt: '2027-01-19', skills: [{ id: 1, name: 'Java' }],
    }] })
  }))
  openFeed()
  expect(await screen.findByRole('heading', { name: 'Подключить склад' })).toBeTruthy()
  expect(screen.getByText('Бюджет')).toBeTruthy()
  expect(screen.getByText('19.01.2027')).toBeTruthy()
  expect(screen.getByText('Java')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Меню аккаунта: Ирина' }))
  expect(screen.getByRole('link', { name: 'Поиск заданий' }).getAttribute('aria-current')).toBe('page')
  fireEvent.click(screen.getByRole('button', { name: 'Вперёд' }))
  expect(await screen.findByRole('heading', { name: 'Проверить интеграцию' })).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Вперёд' }).disabled).toBe(true)
})

it('открывает каждое задание из каталога по его прямой ссылке', async () => {
  const items = ['Первое задание', 'Второе задание'].map((title, index) => ({
    id: 'id-' + index, title, description: 'Полный текст ' + index, acceptanceCriteria: 'Проверка ' + index,
    budgetMin: 15000, deadlineAt: '2027-01-19', skills: [],
  }))
  vi.stubGlobal('fetch', vi.fn(async url => {
    if (url === '/api/v1/orders?page=0') {
      return Response.json({ items, totalPages: 1, totalItems: items.length })
    }
    return Response.json(items.find(item => url === '/api/v1/orders/' + item.id))
  }))
  openFeed()
  const paths = []
  for (const item of items) {
    const link = await screen.findByRole('link', { name: item.title })
    paths.push(link.getAttribute('href'))
  }
  for (const [index, path] of paths.entries()) {
    cleanup()
    openFeed(path)
    const item = items[index]
    expect(await screen.findByRole('heading', { level: 1, name: item.title })).toBeTruthy()
    expect(screen.getByText(item.description)).toBeTruthy()
    expect(screen.getByText(item.acceptanceCriteria)).toBeTruthy()
    expect(screen.getByText('19.01.2027')).toBeTruthy()
    expect(screen.getByText(/15\s000/)).toBeTruthy()
  }
})

it('показывает сообщение и путь в каталог для отсутствующего задания', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 404 })))
  openFeed('/orders/missing')
  expect(await screen.findByRole('heading', { name: 'Задание не найдено' })).toBeTruthy()
  expect(screen.getByRole('link', { name: 'К списку заданий' }).getAttribute('href')).toBe('/orders')
})

it('при сбое позволяет повторить запрос и показывает сообщение для пустого списка', async () => {
  vi.stubGlobal('fetch', vi.fn()
    .mockResolvedValueOnce(new Response(null, { status: 503 }))
    .mockResolvedValueOnce(Response.json({ items: [], totalPages: 0, totalItems: 0 })))
  openFeed()
  expect(screen.getByText('Загружаем задания…')).toBeTruthy()
  expect(await screen.findByRole('alert')).toHaveProperty('textContent', expect.stringContaining('Не удалось загрузить задания.'))
  fireEvent.click(screen.getByRole('button', { name: 'Повторить' }))
  expect(await screen.findByText('Пока нет опубликованных заданий.')).toBeTruthy()
})

it('передаёт условия в API, начинает поиск с первой страницы и восстанавливает список при сбросе', async () => {
  const queries = []
  vi.stubGlobal('fetch', vi.fn(async url => {
    if (url === '/api/v1/skills') {
      return Response.json([{ id: 1, name: 'Java' }, { id: 2, name: 'SQL' }])
    }
    const query = Object.fromEntries(new URL(url, window.location.origin).searchParams)
    queries.push(query)
    const items = query.q ? [] : [{ id: 'one', title: 'Выгрузка остатков', category: 'Другое', skills: [] }]
    return Response.json({ totalPages: items.length ? 2 : 0, totalItems: items.length ? 21 : 0, items })
  }))
  openFeed()
  await screen.findByText('Найдено: 21')
  fireEvent.click(screen.getByRole('button', { name: 'Вперёд' }))
  await screen.findByText('2 из 2')
  const mobile = screen.getByRole('button', { name: 'Фильтры' })
  fireEvent.click(mobile)
  expect(mobile.getAttribute('aria-expanded')).toBe('true')
  fireEvent.click(screen.getByRole('combobox', { name: 'Категория' }))
  fireEvent.click(screen.getByRole('option', { name: 'Другое' }))
  await screen.findByText('1 из 2')
  fireEvent.click(screen.getByText('Выбрать навыки'))
  fireEvent.click(await screen.findByRole('checkbox', { name: 'Java' }))
  fireEvent.click(screen.getByRole('checkbox', { name: 'SQL' }))
  fireEvent.change(screen.getByLabelText('Бюджет от'), { target: { value: '150,50' } })
  fireEvent.change(screen.getByLabelText('Бюджет до'), { target: { value: '100' } })
  expect(screen.getByText('Верхняя граница бюджета ниже нижней.')).toBeTruthy()
  expect(queries.some(query => query.budgetTo === '100')).toBe(false)
  fireEvent.change(screen.getByLabelText('Бюджет до'), { target: { value: '200' } })
  expect(mobile.textContent).toBe('Фильтры · 5')
  fireEvent.click(screen.getByRole('combobox', { name: 'Сортировка' }))
  fireEvent.click(screen.getByRole('option', { name: 'Сначала ближайший срок' }))
  fireEvent.change(screen.getByRole('searchbox', { name: 'Поиск по названию и описанию' }), { target: { value: ' отчёт ' } })
  await screen.findByText('По вашим условиям заданий не найдено')
  expect(queries.at(-1)).toEqual({ page: '0', q: 'отчёт', category: 'Другое', skillIds: '1,2',
    budgetFrom: '150.5', budgetTo: '200', sort: 'deadlineAt,asc' })
  fireEvent.click(screen.getByRole('button', { name: 'Сбросить фильтры' }))
  await screen.findByText('Найдено: 21')
  expect(queries.at(-1)).toEqual({ page: '0', sort: 'deadlineAt,asc' })
  expect(screen.getByRole('searchbox', { name: 'Поиск по названию и описанию' }).value).toBe('')
  fireEvent.click(screen.getByRole('button', { name: 'Вперёд' }))
  await screen.findByText('2 из 2')
  fireEvent.click(screen.getByRole('combobox', { name: 'Сортировка' }))
  fireEvent.click(screen.getByRole('option', { name: 'Сначала большой бюджет' }))
  await waitFor(() => expect(queries.at(-1)).toEqual({ page: '0', sort: 'budgetMax,desc' }))
})
