// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { clearSession, saveSession } from './auth.js'

const order = { id: 'work', title: 'Интеграция', description: 'Подключить магазин', category: 'Legacy', deadlineAt: '2099-01-01',
  budgetMin: 125, budgetMax: 350, ndaRequired: true, acceptanceCriteria: 'Проверить выгрузку', skills: [], status: 'PUBLISHED',
  canEdit: true, canCancel: true }
const offers = [
  { id: 'one', coverLetter: 'Сначала настрою стенд.', price: 125.55, durationDays: 2, status: 'PENDING', executor: { userId: 'ann', displayName: 'Анна' } },
  { id: 'two', coverLetter: 'Начну с проверки API.', price: 180, durationDays: 3, status: 'PENDING', executor: { userId: 'ivan', displayName: 'Иван' } },
]
const deal = { id: 'deal-1', orderId: 'work', orderTitle: 'Интеграция', proposalId: 'one', customer: { id: 'customer', name: 'Ирина' },
  executor: { id: 'ann', name: 'Анна' }, amount: 125.55, currency: 'RUB', commissionRate: 12, commissionAmount: 15.07, executorPayout: 110.48,
  status: 'IN_REVIEW', deadlineAt: '2099-01-01', ndaRequired: true, createdAt: '2026-12-10T10:00:00Z' }
const submission = { id: 's1', dealId: 'deal-1', comment: 'Готово к приёмке', status: 'SUBMITTED', revisionComment: null,
  submittedAt: '2026-12-10T10:00:00Z', files: [{ id: 'f1', originalName: 'result.zip', contentType: 'application/zip', sizeBytes: 1024 }] }
const rate = { ratePercent: 12, updatedAt: '2026-12-01T10:00:00Z' }

function open(path, role = 'CUSTOMER', id = role.toLowerCase()) {
  saveSession({ id, role, fullName: 'Пользователь' }, { accessToken: 'access', expiresIn: 900 })
  window.history.replaceState(null, '', path)
  render(<App />)
}

function serve(routes) {
  const calls = []
  vi.stubGlobal('fetch', vi.fn(async (url, options = {}) => {
    const method = options.method ?? 'GET'
    calls.push({ method, url, options })
    const route = routes[method + ' ' + url] ?? (method === 'GET' && url.endsWith('/payments') ? () => Response.json([]) : null)
    return route ? route(options) : Response.json({}, { status: 404 })
  }))
  return calls
}

function openMenu() {
  fireEvent.click(screen.getByRole('button', { name: /Меню аккаунта/ }))
}

beforeEach(() => {
  // jsdom provides the dialog element but does not implement its top-layer methods.
  Object.defineProperties(HTMLDialogElement.prototype, {
    showModal: { configurable: true, value() { this.open = true } },
    close: { configurable: true, value() { this.open = false } },
  })
})

afterEach(() => {
  cleanup()
  clearSession()
  vi.unstubAllGlobals()
  window.history.replaceState(null, '', '/')
})

function ownerRoutes(extra = {}, orderOverride = order) {
  return {
    'GET /api/v1/orders/my/work': () => Response.json(orderOverride),
    'GET /api/v1/orders/work/proposals': () => Response.json(offers),
    'GET /api/v1/commission/preview?amount=125.55': () => Response.json({ ratePercent: 12, amount: 125.55, commissionAmount: 15.07,
      executorPayout: 110.48 }),
    ...extra,
  }
}

it('владелец подтверждает выбор исполнителя, видит расчёт комиссии и ссылку на созданную сделку', async () => {
  const calls = serve(ownerRoutes({ 'POST /api/v1/proposals/one/accept': () => Response.json(deal, { status: 201 }) }))
  open('/orders/work')
  fireEvent.click((await screen.findAllByRole('button', { name: 'Выбрать исполнителя' }))[0])
  const dialog = await screen.findByRole('alertdialog')
  expect(within(dialog).getByText(/Анна выполнит задание за 125,55/)).toBeTruthy()
  expect(await within(dialog).findByText(/Комиссия платформы 12 %: 15,07/)).toBeTruthy()
  expect(within(dialog).getByText(/Исполнитель получит 110,48/)).toBeTruthy()

  fireEvent.click(within(dialog).getByRole('button', { name: 'Выбрать исполнителя' }))
  const link = await screen.findByRole('link', { name: 'Перейти к сделке' })
  expect(link.getAttribute('href')).toBe('/deals/deal-1')
  await waitFor(() => expect(document.activeElement).toBe(link))
  const accept = calls.find(call => call.url === '/api/v1/proposals/one/accept')
  expect(accept.method).toBe('POST')
  expect(accept.options.headers.Authorization).toBe('Bearer access')
  expect(within(screen.getByRole('link', { name: 'Анна' }).closest('article')).getByText('Выбран')).toBeTruthy()
  expect(within(screen.getByRole('link', { name: 'Иван' }).closest('article')).getByText('Отклонён')).toBeTruthy()
  expect(screen.queryAllByRole('button', { name: /Выбрать исполнителя|Отклонить/ })).toHaveLength(0)
})

it('в диалоге выбора показывает комиссию и выплату по расчёту сервера, а не по округлению в браузере', async () => {
  serve(ownerRoutes({
    'GET /api/v1/orders/work/proposals': () => Response.json([{ ...offers[0], price: 128.2 }]),
    'GET /api/v1/commission/preview?amount=128.2': () => Response.json({ ratePercent: 12.5, amount: 128.2, commissionAmount: 16.03,
      executorPayout: 112.17 }),
  }))
  open('/orders/work')
  fireEvent.click(await screen.findByRole('button', { name: 'Выбрать исполнителя' }))
  const dialog = await screen.findByRole('alertdialog')
  expect(await within(dialog).findByText(/Комиссия платформы 12,5 %: 16,03/)).toBeTruthy()
  expect(within(dialog).getByText(/Исполнитель получит 112,17/)).toBeTruthy()
})

it('показывает условия сделки на этапе ожидания оплаты', async () => {
  serve({
    'GET /api/v1/deals/deal-1': () => Response.json({ ...deal, status: 'PENDING_FUNDING', description: 'Сделать сайт\nс формой заявки',
      acceptanceCriteria: null }),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json([]),
  })
  open('/deals/deal-1', 'EXECUTOR', 'ann')
  const terms = await screen.findByRole('region', { name: 'Условия сделки' })
  expect(within(terms).getByText(/Сделать сайт/).textContent).toBe('Сделать сайт\nс формой заявки')
  expect(within(terms).getByText('Не указаны')).toBeTruthy()
  expect(screen.getByRole('heading', { name: 'Сданный результат' })).toBeTruthy()
})

it('исполнитель сдаёт результат ссылкой без файлов, а стороны видят ссылку', async () => {
  const state = { status: 'IN_PROGRESS', submissions: [] }
  const linked = { ...submission, comment: 'Сайт опубликован', resultUrl: 'https://site.example.test', files: [] }
  const calls = serve({
    'GET /api/v1/deals/deal-1': () => Response.json({ ...deal, status: state.status, description: 'Сделать сайт',
      acceptanceCriteria: 'Открывается главная' }),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json(state.submissions),
    'POST /api/v1/deals/deal-1/submissions': () => {
      state.status = 'IN_REVIEW'
      state.submissions = [linked]
      return Response.json(linked, { status: 201 })
    },
  })
  open('/deals/deal-1', 'EXECUTOR', 'ann')
  expect(await screen.findByText('Открывается главная')).toBeTruthy()
  fireEvent.change(await screen.findByLabelText('Описание результата'), { target: { value: 'Сайт опубликован' } })
  fireEvent.change(screen.getByLabelText('Ссылка на результат'), { target: { value: 'javascript:alert(1)' } })
  fireEvent.click(screen.getByRole('button', { name: 'Сдать результат' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Укажите ссылку, которая начинается с http:// или https://.')
  expect(calls.some(call => call.method === 'POST')).toBe(false)

  fireEvent.change(screen.getByLabelText('Ссылка на результат'), { target: { value: ' https://site.example.test ' } })
  fireEvent.click(screen.getByRole('button', { name: 'Сдать результат' }))
  const link = await screen.findByRole('link', { name: 'https://site.example.test' })
  expect(link.getAttribute('href')).toBe('https://site.example.test')
  expect(link.getAttribute('rel')).toBe('noopener noreferrer')
  const sent = calls.find(call => call.url === '/api/v1/deals/deal-1/submissions' && call.method === 'POST')
  expect(JSON.parse(sent.options.body)).toEqual({ comment: 'Сайт опубликован', fileIds: [], resultUrl: 'https://site.example.test' })
  expect(calls.some(call => call.url === '/api/v1/files')).toBe(false)
})

it('показывает ошибку выбора в диалоге, не меняет список и возвращает фокус при отмене', async () => {
  serve(ownerRoutes({ 'POST /api/v1/proposals/one/accept': () => Response.json({ code: 'INVALID_STATE' }, { status: 409 }) }))
  open('/orders/work')
  const trigger = (await screen.findAllByRole('button', { name: 'Выбрать исполнителя' }))[0]
  fireEvent.click(trigger)
  const dialog = await screen.findByRole('alertdialog')
  fireEvent.click(within(dialog).getByRole('button', { name: 'Выбрать исполнителя' }))
  expect((await within(dialog).findByRole('alert')).textContent).toBe('Отклик уже обработан. Обновите страницу.')
  expect(screen.queryByRole('link', { name: 'Перейти к сделке' })).toBeNull()

  fireEvent.click(within(dialog).getByRole('button', { name: 'Не выбирать' }))
  await waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull())
  expect(document.activeElement).toBe(trigger)
  expect(screen.getAllByRole('button', { name: 'Выбрать исполнителя' })).toHaveLength(2)
})

it('показывает сообщение о сетевой ошибке при выборе исполнителя', async () => {
  serve(ownerRoutes({ 'POST /api/v1/proposals/one/accept': () => { throw new TypeError('offline') } }))
  open('/orders/work')
  fireEvent.click((await screen.findAllByRole('button', { name: 'Выбрать исполнителя' }))[0])
  const dialog = await screen.findByRole('alertdialog')
  fireEvent.click(within(dialog).getByRole('button', { name: 'Выбрать исполнителя' }))
  expect((await within(dialog).findByRole('alert')).textContent).toMatch(/Проверьте подключение/)
})

it('владелец отклоняет отклик без диалога, остальные отклики остаются доступными', async () => {
  const calls = serve(ownerRoutes({ 'POST /api/v1/proposals/two/reject': () => Response.json({ status: 'REJECTED' }) }))
  open('/orders/work')
  const card = within((await screen.findByRole('link', { name: 'Иван' })).closest('article'))
  fireEvent.click(card.getByRole('button', { name: 'Отклонить' }))
  expect(await card.findByText('Отклонён')).toBeTruthy()
  expect(calls.some(call => call.url === '/api/v1/proposals/two/reject' && call.method === 'POST')).toBe(true)
  expect(screen.getAllByRole('button', { name: 'Выбрать исполнителя' })).toHaveLength(1)
})

it('сообщает, если отклик уже обработан при отклонении', async () => {
  serve(ownerRoutes({ 'POST /api/v1/proposals/two/reject': () => Response.json({ code: 'INVALID_STATE' }, { status: 409 }) }))
  open('/orders/work')
  const card = within((await screen.findByRole('link', { name: 'Иван' })).closest('article'))
  fireEvent.click(card.getByRole('button', { name: 'Отклонить' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Отклик уже обработан. Обновите страницу.')
})

it('не предлагает выбор или отклонение, когда приём откликов завершён', async () => {
  serve(ownerRoutes({}, { ...order, status: 'IN_PROGRESS', canEdit: false, canCancel: false }))
  open('/orders/work')
  await screen.findByRole('link', { name: 'Иван' })
  expect(screen.queryByRole('button', { name: 'Выбрать исполнителя' })).toBeNull()
  expect(screen.queryByRole('button', { name: 'Отклонить' })).toBeNull()
})

it('исполнитель отзывает свой отклик, а у принятого видит ссылку на сделки', async () => {
  const items = [
    { id: 'p1', orderId: 'open', orderTitle: 'Открытое', orderStatus: 'PUBLISHED', status: 'PENDING', coverLetter: 'Сделаю', price: 100, durationDays: 2 },
    { id: 'p2', orderId: 'work', orderTitle: 'Принятое', orderStatus: 'IN_PROGRESS', status: 'ACCEPTED', coverLetter: 'Сделаю', price: 200, durationDays: 4 },
  ]
  const calls = serve({
    'GET /api/v1/proposals/my?page=0': () => Response.json({ items, page: 0, totalPages: 1 }),
    'POST /api/v1/proposals/p1/withdraw': () => Response.json({ status: 'WITHDRAWN' }),
  })
  open('/proposals/my', 'EXECUTOR')
  await screen.findByRole('heading', { name: 'Открытое' })
  expect(screen.getAllByRole('button', { name: 'Отозвать отклик' })).toHaveLength(1)
  expect(screen.getByRole('link', { name: 'Перейти к сделкам' }).getAttribute('href')).toBe('/deals')

  fireEvent.click(screen.getByRole('button', { name: 'Отозвать отклик' }))
  expect(await within(screen.getByRole('heading', { name: 'Открытое' }).closest('article')).findByText('Отозван')).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Отозвать отклик' })).toBeNull()
  expect(calls.some(call => call.url === '/api/v1/proposals/p1/withdraw' && call.method === 'POST')).toBe(true)
})

it('показывает ошибку, если отклик нельзя отозвать', async () => {
  const items = [{ id: 'p1', orderId: 'open', orderTitle: 'Открытое', orderStatus: 'PUBLISHED', status: 'PENDING', coverLetter: 'Сделаю', price: 100, durationDays: 2 }]
  serve({
    'GET /api/v1/proposals/my?page=0': () => Response.json({ items, page: 0, totalPages: 1 }),
    'POST /api/v1/proposals/p1/withdraw': () => Response.json({ code: 'INVALID_STATE' }, { status: 409 }),
  })
  open('/proposals/my', 'EXECUTOR')
  fireEvent.click(await screen.findByRole('button', { name: 'Отозвать отклик' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Отклик уже обработан. Обновите страницу.')
})

it('показывает заказчику список сделок с исполнителем и фильтром по статусу', async () => {
  const calls = serve({
    'GET /api/v1/deals?page=0': () => Response.json({ items: [{ ...deal, status: 'IN_PROGRESS' }], page: 0, size: 20, totalItems: 1, totalPages: 1 }),
    'GET /api/v1/deals?page=0&status=COMPLETED': () => Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }),
  })
  open('/deals')
  const link = await screen.findByRole('link', { name: 'Интеграция' })
  expect(link.getAttribute('href')).toBe('/deals/deal-1')
  const card = within(link.closest('article'))
  expect(card.getByText('В работе')).toBeTruthy()
  expect(card.getByText('Исполнитель')).toBeTruthy()
  expect(card.getByText('Анна')).toBeTruthy()
  expect(card.getByText(/125,55/)).toBeTruthy()
  expect(card.queryByText('К выплате')).toBeNull()
  openMenu()
  expect(screen.getByRole('link', { name: 'Сделки' }).getAttribute('aria-current')).toBe('page')
  openMenu()

  fireEvent.click(screen.getByRole('combobox', { name: 'Статус сделки' }))
  fireEvent.click(screen.getByRole('option', { name: 'Завершена' }))
  expect(await screen.findByText('Сделок с таким статусом нет.')).toBeTruthy()
  expect(calls.some(call => call.url === '/api/v1/deals?page=0&status=COMPLETED')).toBe(true)
})

it('показывает исполнителю заказчика и сумму к выплате', async () => {
  serve({ 'GET /api/v1/deals?page=0': () => Response.json({ items: [deal], page: 0, size: 20, totalItems: 1, totalPages: 1 }) })
  open('/deals', 'EXECUTOR', 'ann')
  const card = within((await screen.findByRole('link', { name: 'Интеграция' })).closest('article'))
  expect(card.getByText('Заказчик')).toBeTruthy()
  expect(card.getByText('Ирина')).toBeTruthy()
  expect(card.getByText('К выплате')).toBeTruthy()
  expect(card.getByText(/110,48/)).toBeTruthy()
  expect(card.getByText('На приёмке')).toBeTruthy()
})

it('показывает пустой список и листает страницы сделок', async () => {
  const calls = serve({
    'GET /api/v1/deals?page=0': () => Response.json({ items: [deal], page: 0, size: 20, totalItems: 21, totalPages: 2 }),
    'GET /api/v1/deals?page=1': () => Response.json({ items: [], page: 1, size: 20, totalItems: 21, totalPages: 2 }),
  })
  open('/deals')
  await screen.findByRole('link', { name: 'Интеграция' })
  fireEvent.click(screen.getByRole('button', { name: 'Вперёд' }))
  expect(await screen.findByText(/Сделок пока нет\. Они появятся, когда вы выберете исполнителя/)).toBeTruthy()
  expect(calls.some(call => call.url === '/api/v1/deals?page=1')).toBe(true)
})

const nda = { renderedBody: 'Соглашение по сделке № 1', status: 'SENT', createdAt: deal.createdAt, decidedAt: null }

it('заказчик видит текст до подтверждения и направляет NDA даже без отметки в задании', async () => {
  let sent = false
  const calls = serve({
    'GET /api/v1/deals/deal-1': () => Response.json({ ...deal, ndaRequired: false }),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json([]),
    'GET /api/v1/deals/deal-1/nda': () => sent ? Response.json(nda) : new Response(null, { status: 404 }),
    'GET /api/v1/deals/deal-1/nda/preview': () => new Response(nda.renderedBody, { headers: { ETag: '"draft"' } }),
    'POST /api/v1/deals/deal-1/nda': () => {
      sent = true
      return Response.json(nda, { status: 201 })
    },
  })
  open('/deals/deal-1')
  const create = await screen.findByRole('button', { name: 'Сформировать NDA' })
  fireEvent.click(create)
  expect(within(await screen.findByRole('dialog')).getByText(nda.renderedBody)).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Отмена' }))
  expect(screen.queryByRole('dialog')).toBeNull()
  expect(sent).toBe(false)
  fireEvent.click(create)
  fireEvent.click(await screen.findByRole('button', { name: 'Направить NDA' }))
  expect(await screen.findByText('Ожидает решения')).toBeTruthy()
  expect(screen.getByText(/^Направлен /)).toBeTruthy()
  expect(screen.queryByText(nda.renderedBody)).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Открыть документ' }))
  expect(within(screen.getByRole('dialog')).getByText(nda.renderedBody)).toBeTruthy()
  expect(screen.queryByRole('button', { name: /Направить NDA|Принять условия|Отклонить NDA/ })).toBeNull()
  expect(calls.find(call => call.method === 'POST').options.headers['If-Match']).toBe('"draft"')
})

it('при изменении шаблона или данных сторон требуется новый предпросмотр', async () => {
  serve({
    'GET /api/v1/deals/deal-1': () => Response.json(deal),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json([]),
    'GET /api/v1/deals/deal-1/nda/preview': () => new Response(nda.renderedBody, { headers: { ETag: '"old"' } }),
    'POST /api/v1/deals/deal-1/nda': () => new Response(null, { status: 412 }),
  })
  open('/deals/deal-1')
  fireEvent.click(await screen.findByRole('button', { name: 'Сформировать NDA' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Направить NDA' }))
  expect(await screen.findByText(/Текст NDA изменился/)).toBeTruthy()
  expect(screen.queryByText(nda.renderedBody)).toBeNull()
  expect(screen.getByRole('button', { name: 'Сформировать NDA' })).toBeTruthy()
})

it.each([
  ['Принять условия', 'ACCEPTED', 'Принят'],
  ['Отклонить NDA', 'REJECTED', 'Отклонён'],
])('исполнитель может однократно выбрать «%s»', async (action, status, label) => {
  let document = nda
  const calls = serve({
    'GET /api/v1/deals/deal-1': () => Response.json(deal),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json([]),
    'GET /api/v1/deals/deal-1/nda': () => Response.json(document),
    'POST /api/v1/deals/deal-1/nda/decision': options => {
      document = { ...nda, ...JSON.parse(options.body), decidedAt: '2026-12-11T12:00:00Z' }
      return Response.json(document)
    },
  })
  open('/deals/deal-1', 'EXECUTOR', 'ann')
  const review = await screen.findByRole('button', { name: 'Рассмотреть NDA' })
  expect(screen.queryByText(nda.renderedBody)).toBeNull()
  fireEvent.click(review)
  expect(within(screen.getByRole('dialog')).getByText(nda.renderedBody)).toBeTruthy()
  fireEvent(screen.getByRole('dialog'), new Event('cancel', { cancelable: true }))
  expect(screen.queryByRole('dialog')).toBeNull()
  fireEvent.click(review)
  fireEvent.click(screen.getByRole('button', { name: action }))
  expect(await screen.findByText(label)).toBeTruthy()
  expect(screen.getByText(/^Решение принято /)).toBeTruthy()
  expect(screen.queryByRole('dialog')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Открыть документ' }))
  expect(within(screen.getByRole('dialog')).getByText(nda.renderedBody)).toBeTruthy()
  expect(screen.queryByRole('button', { name: /Принять условия|Отклонить NDA/ })).toBeNull()
  expect(JSON.parse(calls.find(call => call.method === 'POST').options.body)).toEqual({ status })
})

it('показывает условия сделки и сданный результат, а заказчик возвращает его на доработку', async () => {
  const state = { status: 'IN_REVIEW', revision: null }
  const calls = serve({
    'GET /api/v1/deals/deal-1': () => Response.json({ ...deal, status: state.status }),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json([{ ...submission, revisionComment: state.revision,
      status: state.revision ? 'REVISION_REQUESTED' : 'SUBMITTED' }]),
    'POST /api/v1/deals/deal-1/request-revision': options => {
      state.status = 'IN_PROGRESS'
      state.revision = JSON.parse(options.body).comment
      return Response.json({ ...deal, status: 'IN_PROGRESS' })
    },
  })
  open('/deals/deal-1')
  expect(await screen.findByRole('heading', { name: 'Интеграция' })).toBeTruthy()
  expect(screen.getByText('На приёмке')).toBeTruthy()
  expect(screen.getByText(/12 % \(15,07/)).toBeTruthy()
  expect(screen.getByText('Требуется')).toBeTruthy()
  expect(screen.getByRole('link', { name: 'Анна' }).getAttribute('href')).toBe('/executors/ann')
  expect(await screen.findByText('Готово к приёмке')).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Скачать result.zip' })).toBeTruthy()
  expect(screen.queryByRole('heading', { name: 'Сдать результат' })).toBeNull()

  fireEvent.click(screen.getByRole('button', { name: 'Запросить доработку' }))
  const dialog = await screen.findByRole('dialog')
  fireEvent.click(within(dialog).getByRole('button', { name: 'Вернуть на доработку' }))
  expect((await within(dialog).findByRole('alert')).textContent).toBe('Опишите, что нужно исправить.')
  expect(calls.some(call => call.method === 'POST')).toBe(false)

  fireEvent.change(within(dialog).getByLabelText('Что нужно исправить'), { target: { value: '  Не работает вход  ' } })
  fireEvent.click(within(dialog).getByRole('button', { name: 'Вернуть на доработку' }))
  expect(await screen.findByText('Комментарий заказчика: Не работает вход')).toBeTruthy()
  expect(screen.getByText('Возвращён на доработку')).toBeTruthy()
  expect(screen.getByText('В работе')).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Запросить доработку' })).toBeNull()
  expect(screen.queryByRole('dialog')).toBeNull()
  const request = calls.find(call => call.method === 'POST')
  expect(request.options.headers.Authorization).toBe('Bearer access')
  expect(JSON.parse(request.options.body)).toEqual({ comment: 'Не работает вход' })
})

it('показывает ошибки запроса доработки и позволяет закрыть диалог', async () => {
  serve({
    'GET /api/v1/deals/deal-1': () => Response.json(deal),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json([submission]),
    'POST /api/v1/deals/deal-1/request-revision': () => Response.json({ code: 'INVALID_STATE' }, { status: 409 }),
  })
  open('/deals/deal-1')
  fireEvent.click(await screen.findByRole('button', { name: 'Запросить доработку' }))
  const dialog = await screen.findByRole('dialog')
  fireEvent.change(within(dialog).getByLabelText('Что нужно исправить'), { target: { value: 'Исправить' } })
  fireEvent.click(within(dialog).getByRole('button', { name: 'Вернуть на доработку' }))
  expect((await within(dialog).findByRole('alert')).textContent).toBe('Статус сделки изменился. Обновите страницу.')
  fireEvent.click(within(dialog).getByRole('button', { name: 'Отмена' }))
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
})

it('исполнитель сдаёт результат: загружает файлы и отправляет сдачу на приёмку', async () => {
  const state = { status: 'IN_PROGRESS', submissions: [] }
  const calls = serve({
    'GET /api/v1/deals/deal-1': () => Response.json({ ...deal, status: state.status }),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json(state.submissions),
    'POST /api/v1/files': () => Response.json({ id: 'f1', originalName: 'result.zip', contentType: 'application/zip', sizeBytes: 5 }, { status: 201 }),
    'POST /api/v1/deals/deal-1/submissions': () => {
      state.status = 'IN_REVIEW'
      state.submissions = [submission]
      return Response.json(submission, { status: 201 })
    },
  })
  open('/deals/deal-1', 'EXECUTOR', 'ann')
  expect(await screen.findByRole('heading', { name: 'Сдать результат' })).toBeTruthy()
  expect(await screen.findByText('Результат ещё не сдан.')).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Запросить доработку' })).toBeNull()

  fireEvent.click(screen.getByRole('button', { name: 'Сдать результат' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Опишите результат работы.')
  expect(document.activeElement).toBe(screen.getByLabelText('Описание результата'))
  fireEvent.change(screen.getByLabelText('Описание результата'), { target: { value: '  Готово к приёмке  ' } })
  fireEvent.click(screen.getByRole('button', { name: 'Сдать результат' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Приложите файл или укажите ссылку на результат.')
  expect(calls.some(call => call.method === 'POST')).toBe(false)

  const file = new File(['hello'], 'result.zip', { type: 'application/zip' })
  fireEvent.change(screen.getByLabelText('Файлы результата'), { target: { files: [file] } })
  fireEvent.click(screen.getByRole('button', { name: 'Сдать результат' }))

  expect(await screen.findByRole('button', { name: 'Скачать result.zip' })).toBeTruthy()
  expect(screen.getByText('На приёмке')).toBeTruthy()
  expect(screen.queryByRole('heading', { name: 'Сдать результат' })).toBeNull()
  const upload = calls.find(call => call.url === '/api/v1/files')
  expect(upload.options.headers.Authorization).toBe('Bearer access')
  expect(upload.options.body.get('purpose')).toBe('DELIVERABLE')
  expect(upload.options.body.get('file').name).toBe('result.zip')
  const sent = calls.find(call => call.url === '/api/v1/deals/deal-1/submissions' && call.method === 'POST')
  expect(JSON.parse(sent.options.body)).toEqual({ comment: 'Готово к приёмке', fileIds: ['f1'] })
})

it('не загружает слишком большие файлы и сообщает об ошибках сдачи', async () => {
  const calls = serve({
    'GET /api/v1/deals/deal-1': () => Response.json({ ...deal, status: 'IN_PROGRESS' }),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json([]),
    'POST /api/v1/files': () => Response.json({ id: 'f1' }, { status: 201 }),
    'POST /api/v1/deals/deal-1/submissions': () => Response.json({ code: 'INVALID_STATE' }, { status: 409 }),
  })
  open('/deals/deal-1', 'EXECUTOR', 'ann')
  const input = await screen.findByLabelText('Файлы результата')
  fireEvent.change(screen.getByLabelText('Описание результата'), { target: { value: 'Готово' } })
  const big = new File(['x'], 'big.bin')
  Object.defineProperty(big, 'size', { value: 11 * 1024 * 1024 })
  fireEvent.change(input, { target: { files: [big] } })
  fireEvent.click(screen.getByRole('button', { name: 'Сдать результат' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Каждый файл должен быть непустым и не больше 10 МБ.')
  expect(calls.some(call => call.method === 'POST')).toBe(false)

  fireEvent.click(screen.getByRole('button', { name: 'Убрать big.bin' }))
  fireEvent.change(input, { target: { files: [new File(['ok'], 'a.zip')] } })
  expect(screen.getByText('a.zip')).toBeTruthy()
  expect(screen.queryByText('big.bin')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Сдать результат' }))
  await waitFor(() => expect(screen.getByRole('alert').textContent).toBe('Статус сделки изменился. Обновите страницу.'))
})

it('не показывает заказчику форму сдачи, а исполнителю кнопку доработки', async () => {
  serve({
    'GET /api/v1/deals/deal-1': () => Response.json({ ...deal, status: 'IN_PROGRESS' }),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json([]),
  })
  open('/deals/deal-1')
  await screen.findByRole('heading', { name: 'Интеграция' })
  expect(screen.queryByRole('heading', { name: 'Сдать результат' })).toBeNull()
  expect(screen.queryByRole('button', { name: 'Запросить доработку' })).toBeNull()
})

it('сообщает, если сделка недоступна пользователю', async () => {
  serve({
    'GET /api/v1/deals/deal-1': () => Response.json({ code: 'FORBIDDEN' }, { status: 403 }),
    'GET /api/v1/deals/deal-1/submissions': () => Response.json({ code: 'FORBIDDEN' }, { status: 403 }),
  })
  open('/deals/deal-1')
  expect((await screen.findByRole('alert')).textContent).toBe('Сделка не найдена или недоступна.')
})

it('администратор меняет ставку комиссии и видит сообщения о неверных значениях', async () => {
  const calls = serve({
    'GET /api/v1/commission/current': () => Response.json(rate),
    'PUT /api/v1/admin/commission': options => {
      const value = JSON.parse(options.body).ratePercent
      return value === 12.345 ? Response.json({ code: 'COMMISSION_OUT_OF_RANGE' }, { status: 400 })
        : Response.json({ ratePercent: value, updatedAt: '2026-12-11T10:00:00Z' })
    },
  })
  open('/admin/commission', 'ADMIN')
  expect(await screen.findByText('12 %')).toBeTruthy()
  const field = screen.getByLabelText('Новая ставка, %')
  expect(field.value).toBe('12')

  fireEvent.change(field, { target: { value: '20' } })
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить ставку' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Введите ставку от 10 до 15 %.')
  expect(calls.some(call => call.method === 'PUT')).toBe(false)

  fireEvent.change(field, { target: { value: '12,345' } })
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить ставку' }))
  await waitFor(() => expect(screen.getByRole('alert').textContent).toBe('Ставка должна быть от 10 до 15 % с точностью до сотых.'))

  fireEvent.change(screen.getByLabelText('Новая ставка, %'), { target: { value: '12,5' } })
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить ставку' }))
  expect(await screen.findByText('Ставка комиссии обновлена.')).toBeTruthy()
  expect(screen.getByText('12,5 %')).toBeTruthy()
  const saved = calls.filter(call => call.method === 'PUT').at(-1)
  expect(saved.options.headers.Authorization).toBe('Bearer access')
  expect(JSON.parse(saved.options.body)).toEqual({ ratePercent: 12.5 })
  openMenu()
  expect(screen.getByRole('link', { name: 'Комиссия платформы' }).getAttribute('aria-current')).toBe('page')
  expect(screen.queryByRole('link', { name: 'Сделки' })).toBeNull()
})

it('показывает исполнителю ссылку на сделки и не пускает не администратора на страницу комиссии', async () => {
  const calls = serve({ 'GET /api/v1/deals?page=0': () => Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }) })
  open('/deals', 'EXECUTOR', 'ann')
  await screen.findByText(/Сделок пока нет/)
  openMenu()
  expect(screen.getByRole('link', { name: 'Сделки' }).getAttribute('href')).toBe('/deals')
  expect(screen.queryByRole('link', { name: 'Комиссия платформы' })).toBeNull()
  cleanup()

  window.history.replaceState(null, '', '/admin/commission')
  render(<App />)
  await waitFor(() => expect(window.location.pathname).not.toBe('/admin/commission'))
  expect(calls.some(call => call.url === '/api/v1/commission/current')).toBe(false)
})
