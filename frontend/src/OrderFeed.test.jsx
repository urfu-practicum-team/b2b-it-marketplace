// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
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

it('отправляет предложение с ценой и сроком из карточки задания', async () => {
  const requests = []
  vi.stubGlobal('fetch', vi.fn(async (url, options) => {
    if (url === '/api/v1/orders/work/proposals') {
      requests.push(JSON.parse(options.body))
      return Response.json({}, { status: 201 })
    }
    return Response.json({ id: 'work', title: 'Интеграция', skills: [], proposalAvailability: 'AVAILABLE' })
  }))
  openFeed('/orders/work')
  fireEvent.change(await screen.findByLabelText('Предложение'), { target: { value: 'Сделаю интеграцию и проведу тестирование.' } })
  fireEvent.change(screen.getByLabelText('Цена, ₽'), { target: { value: '150.25' } })
  fireEvent.change(screen.getByLabelText('Срок, дней'), { target: { value: '3' } })
  fireEvent.click(screen.getByRole('button', { name: 'Отправить отклик' }))
  expect(await screen.findByText('Ваш отклик отправлен.')).toBeTruthy()
  expect(requests).toEqual([{ coverLetter: 'Сделаю интеграцию и проведу тестирование.', price: 150.25, durationDays: 3 }])
})

it('при вводе цены показывает исполнителю комиссию и сумму к получению по расчёту сервера', async () => {
  const previews = []
  vi.stubGlobal('fetch', vi.fn(async url => {
    if (url.startsWith('/api/v1/commission/preview')) {
      previews.push(url)
      return Response.json({ ratePercent: 12, amount: 20000, commissionAmount: 2400, executorPayout: 17600 })
    }
    return Response.json({ id: 'work', title: 'Интеграция', skills: [], proposalAvailability: 'AVAILABLE' })
  }))
  openFeed('/orders/work')
  const price = await screen.findByLabelText('Цена, ₽')
  const hint = screen.getByText(/Укажите цену, чтобы увидеть комиссию/)
  expect(price.getAttribute('aria-describedby')).toBe(hint.id)

  fireEvent.change(price, { target: { value: '0' } })
  fireEvent.change(price, { target: { value: '20000' } })
  await waitFor(() => expect(hint.textContent).toMatch(/^Комиссия платформы 12\s% — 2\s400\s₽\. Вы получите примерно 17\s600\s₽\.$/))
  expect(previews).toEqual(['/api/v1/commission/preview?amount=20000'])

  fireEvent.change(price, { target: { value: '1.234' } })
  expect(hint.textContent).toMatch(/Укажите цену/)
})

it.each([
  ['PROPOSAL_EXISTS', 'Ваш отклик отправлен.'],
  ['VERIFICATION_REQUIRED', 'Чтобы откликнуться, нужно подтвердить квалификацию.'],
])('восстанавливает доступность формы из карточки: %s', async (availability, message) => {
  vi.stubGlobal('fetch', vi.fn(async () => Response.json({
    id: 'work', title: 'Интеграция', skills: [], proposalAvailability: availability,
  })))
  openFeed('/orders/work')
  expect(await screen.findByText(message)).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Отправить отклик' })).toBeNull()
})

it.each([
  ['Аудит', 'https://audit.test', 'Аудит', true],
  ['', 'javascript:alert(1)', 'Анна', false],
  [null, 'https://user:pass@company.test', 'Анна', false],
])('показывает заказчика и только безопасный сайт: %s %s', async (companyName, companyWebsite, name, hasLink) => {
  vi.stubGlobal('fetch', vi.fn(async () => Response.json({ title: 'Сверка', skills: [],
    customer: { companyName, fullName: 'Анна', companyWebsite }, proposalAvailability: 'AVAILABLE' })))
  openFeed('/orders/work')
  expect(await screen.findByText(name)).toBeTruthy()
  expect(Boolean(screen.queryByRole('link', { name: 'Сайт компании' }))).toBe(hasLink)
})

it('открывает свои отклики с фильтром и страницами, сохраняет закрытое задание без ссылки', async () => {
  const urls = []
  vi.stubGlobal('fetch', vi.fn(async url => {
    urls.push(url)
    if (url.includes('status=ACCEPTED')) {
      return Response.json({ items: [], totalPages: 0 })
    }
    const closed = url.includes('page=1')
    return Response.json({ items: [{ id: 'offer', orderId: 'work', orderTitle: closed ? 'Закрытое задание' : 'Открытое задание',
      orderStatus: closed ? 'CANCELLED' : 'PUBLISHED', status: 'PENDING', price: 180.5, durationDays: 2 }], totalPages: 2 })
  }))
  openFeed('/proposals/my')
  expect(await screen.findByRole('link', { name: 'Открытое задание' })).toHaveProperty('pathname', '/orders/work')
  expect(within(screen.getByRole('article')).getByText('На рассмотрении')).toBeTruthy()
  expect(screen.getByText(/180,5/)).toBeTruthy()
  expect(screen.getByText('2 дня')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Меню аккаунта: Ирина' }))
  expect(screen.getByRole('link', { name: 'Мои отклики' }).getAttribute('aria-current')).toBe('page')
  fireEvent.click(screen.getByRole('button', { name: 'Вперёд' }))
  expect(await screen.findByRole('heading', { name: 'Закрытое задание' })).toBeTruthy()
  expect(screen.queryByRole('link', { name: 'Закрытое задание' })).toBeNull()
  fireEvent.click(screen.getByRole('combobox', { name: 'Статус отклика' }))
  fireEvent.click(screen.getByRole('option', { name: 'Принят' }))
  expect(await screen.findByText('Откликов с таким статусом нет.')).toBeTruthy()
  expect(urls).toEqual(['/api/v1/proposals/my?page=0', '/api/v1/proposals/my?page=1', '/api/v1/proposals/my?page=0&status=ACCEPTED'])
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
