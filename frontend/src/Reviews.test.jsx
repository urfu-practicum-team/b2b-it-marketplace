// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { clearSession, saveSession } from './auth.js'

const deal = { id: 'deal-1', orderId: 'work', orderTitle: 'Интеграция', proposalId: 'one', customer: { id: 'customer', name: 'Ирина' },
  executor: { id: 'ann', name: 'Анна' }, amount: 100, currency: 'RUB', commissionRate: 12, commissionAmount: 12, executorPayout: 88,
  status: 'COMPLETED', deadlineAt: '2099-01-01', ndaRequired: false, createdAt: '2026-12-10T10:00:00Z', description: 'Описание',
  acceptanceCriteria: 'Критерии' }
const review = { id: 'r1', dealId: 'deal-1', author: { id: 'customer', fullName: 'Ирина Котова' }, targetId: 'ann', rating: 4,
  comment: 'Сделано в срок', createdAt: '2026-12-20T10:00:00Z' }
const profile = { userId: 'ann', displayName: 'Анна', availability: 'AVAILABLE', skills: [], portfolio: [], ratingAvg: 4.5, ratingCount: 2 }

function open(path, routes, role = 'CUSTOMER') {
  const calls = []
  vi.stubGlobal('fetch', vi.fn(async (url, options = {}) => {
    const key = (options.method ?? 'GET') + ' ' + url.slice('/api/v1'.length)
    calls.push({ key, options })
    const route = { 'GET /deals/deal-1': () => Response.json(deal), 'GET /deals/deal-1/submissions': () => Response.json([]),
      'GET /deals/deal-1/payments': () => Response.json([]), ...routes }[key]
    return route ? route(options) : Response.json({}, { status: 404 })
  }))
  saveSession({ id: role.toLowerCase(), role, fullName: 'Пользователь' }, { accessToken: 'access', expiresIn: 900 })
  window.history.replaceState(null, '', path)
  render(<App />)
  return calls
}

function rate(label) {
  fireEvent.click(screen.getByRole('combobox', { name: 'Оценка' }))
  fireEvent.click(screen.getByRole('option', { name: label }))
}

afterEach(() => {
  cleanup()
  clearSession()
  vi.unstubAllGlobals()
  window.history.replaceState(null, '', '/')
})

it('заказчик завершённой сделки публикует отзыв, после чего форма заменяется отзывом', async () => {
  let saved = []
  const calls = open('/deals/deal-1', {
    'GET /deals/deal-1/reviews': () => Response.json(saved),
    'POST /deals/deal-1/reviews': () => {
      saved = [review]
      return Response.json(review, { status: 201 })
    },
  })
  const publish = await screen.findByRole('button', { name: 'Опубликовать отзыв' })
  fireEvent.click(publish)
  expect(screen.getByText('Выберите оценку.')).toBeTruthy()
  expect(screen.getByText('Напишите текст отзыва.')).toBeTruthy()
  expect(document.activeElement).toBe(screen.getByRole('combobox', { name: 'Оценка' }))
  rate('4 — хорошо')
  fireEvent.change(screen.getByLabelText('Текст отзыва'), { target: { value: '   ' } })
  fireEvent.click(publish)
  expect(document.activeElement).toBe(screen.getByLabelText('Текст отзыва'))
  expect(calls.some(call => call.key.startsWith('POST'))).toBe(false)

  fireEvent.change(screen.getByLabelText('Текст отзыва'), { target: { value: '  Сделано в срок  ' } })
  fireEvent.click(publish)
  const section = await screen.findByRole('region', { name: 'Отзыв об исполнителе' })
  expect(await within(section).findByText('Сделано в срок')).toBeTruthy()
  expect(within(section).getByText('Оценка: 4 из 5')).toBeTruthy()
  expect(within(section).queryByRole('button')).toBeNull()
  const posts = calls.filter(call => call.key === 'POST /deals/deal-1/reviews')
  expect(posts).toHaveLength(1)
  expect(JSON.parse(posts[0].options.body)).toEqual({ rating: 4, comment: 'Сделано в срок' })
})

it('при ошибке сохраняет введённое, а уже оставленный отзыв показывает вместо формы', async () => {
  let saved = []
  const answers = [Response.json({ code: 'ERROR' }, { status: 500 }), Response.json({ code: 'REVIEW_EXISTS' }, { status: 409 })]
  open('/deals/deal-1', {
    'GET /deals/deal-1/reviews': () => Response.json(saved),
    'POST /deals/deal-1/reviews': () => answers.shift(),
  })
  await screen.findByRole('button', { name: 'Опубликовать отзыв' })
  rate('5 — отлично')
  fireEvent.change(screen.getByLabelText('Текст отзыва'), { target: { value: 'Отлично' } })
  fireEvent.click(screen.getByRole('button', { name: 'Опубликовать отзыв' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Не удалось опубликовать отзыв. Повторите попытку.')
  expect(screen.getByLabelText('Текст отзыва').value).toBe('Отлично')
  expect(screen.getByRole('combobox', { name: 'Оценка' }).textContent).toBe('5 — отлично')
  saved = [review]
  fireEvent.click(screen.getByRole('button', { name: 'Опубликовать отзыв' }))
  expect(await screen.findByText('Сделано в срок')).toBeTruthy()
})

it('исполнителю форма недоступна, а до завершения сделки отзыва нет', async () => {
  open('/deals/deal-1', { 'GET /deals/deal-1/reviews': () => Response.json([]) }, 'EXECUTOR')
  expect(await screen.findByText('Заказчик ещё не оставил отзыв.')).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Опубликовать отзыв' })).toBeNull()

  cleanup()
  const calls = open('/deals/deal-1', { 'GET /deals/deal-1': () => Response.json({ ...deal, status: 'ACCEPTED' }) })
  expect(await screen.findByRole('heading', { name: 'Сданный результат' })).toBeTruthy()
  expect(screen.queryByRole('heading', { name: 'Отзыв об исполнителе' })).toBeNull()
  expect(calls.some(call => call.key.endsWith('/reviews'))).toBe(false)
})

it('в профиле показывает средний рейтинг, число отзывов и листает отзывы', async () => {
  const page = (number, item) => () => Response.json({ items: [item], page: number, size: 20, totalItems: 2, totalPages: 2 })
  open('/executors/ann', {
    'GET /executors/ann': () => Response.json(profile),
    'GET /users/ann/reviews?page=0': page(0, { ...review, id: 'r2', rating: 5, comment: 'Отличная работа' }),
    'GET /users/ann/reviews?page=1': page(1, review),
  })
  expect(await screen.findByText('4,5 · 2 отзыва')).toBeTruthy()
  const section = screen.getByRole('region', { name: 'Отзывы' })
  expect(await within(section).findByText('Отличная работа')).toBeTruthy()
  expect(within(section).getByText('Оценка: 5 из 5')).toBeTruthy()
  fireEvent.click(within(section).getByRole('button', { name: 'Вперёд' }))
  expect(await within(section).findByText('Сделано в срок')).toBeTruthy()
  expect(within(section).queryByText('Отличная работа')).toBeNull()
})

it('без отзывов показывает «Нет оценок», а ошибку загрузки отзывов позволяет повторить', async () => {
  const answers = [Response.json({}, { status: 500 }), Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })]
  open('/executors/ann', {
    'GET /executors/ann': () => Response.json({ ...profile, ratingAvg: 0, ratingCount: 0 }),
    'GET /users/ann/reviews?page=0': () => answers.shift(),
  })
  expect(await screen.findByText('Нет оценок')).toBeTruthy()
  expect(screen.queryByText(/^0/)).toBeNull()
  fireEvent.click(await screen.findByRole('button', { name: 'Повторить' }))
  expect(await screen.findByText('Отзывов пока нет.')).toBeTruthy()
})
