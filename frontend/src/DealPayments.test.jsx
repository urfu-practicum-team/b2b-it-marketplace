// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { clearSession, saveSession } from './auth.js'

const deal = { id: 'deal-1', orderId: 'work', orderTitle: 'Интеграция', proposalId: 'one', customer: { id: 'customer', name: 'Ирина' },
  executor: { id: 'ann', name: 'Анна' }, amount: 125.55, currency: 'RUB', commissionRate: 12, commissionAmount: 15.07, executorPayout: 110.48,
  status: 'PENDING_FUNDING', deadlineAt: '2099-01-01', ndaRequired: false, createdAt: '2026-12-10T10:00:00Z', fundedAt: null,
  acceptedAt: null, completedAt: null, cancelledAt: null, payoutAccount: null, cancelRequestedBy: null, cancelAgreedAt: null }
const submission = { id: 's1', dealId: 'deal-1', comment: 'Готово', status: 'SUBMITTED', revisionComment: null,
  submittedAt: '2026-12-10T10:00:00Z', files: [] }

function payment(type, status, extra = {}) {
  return { id: type + '-' + status, type, status, amount: type === 'PAYOUT' ? 110.48 : 125.55, currency: 'RUB', failureReason: null,
    createdAt: '2026-12-10T10:00:00Z', completedAt: status === 'PENDING' ? null : '2026-12-10T10:05:00Z', ...extra }
}

function open(path, role = 'CUSTOMER', id = role.toLowerCase()) {
  saveSession({ id, role, fullName: 'Пользователь' }, { accessToken: 'access', expiresIn: 900 })
  window.history.replaceState(null, '', path)
  render(<App />)
}

function serve(state, routes = {}) {
  const calls = []
  vi.stubGlobal('fetch', vi.fn(async (url, options = {}) => {
    const method = options.method ?? 'GET'
    calls.push({ method, url, options })
    const all = {
      'GET /api/v1/deals/deal-1': () => Response.json(state.deal),
      'GET /api/v1/deals/deal-1/submissions': () => Response.json(state.submissions ?? []),
      'GET /api/v1/deals/deal-1/payments': () => Response.json(state.payments),
      ...routes,
    }
    const route = all[method + ' ' + url]
    return route ? route(options) : Response.json({}, { status: 404 })
  }))
  return calls
}

const posted = (calls, url) => calls.filter(call => call.method !== 'GET' && call.url === url)

beforeEach(() => {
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

it.each(['CUSTOMER', 'EXECUTOR'])('%s открывает спор с материалами, приёмка и выплата недоступны', async role => {
  const state = { deal: { ...deal, status: 'IN_REVIEW' }, payments: [payment('DEPOSIT', 'SUCCEEDED')] }
  const calls = serve(state, {
    'POST /api/v1/files': () => Response.json({ id: 'proof' }),
    'POST /api/v1/deals/deal-1/disputes': () => {
      state.deal.status = 'DISPUTED'
      state.deal.dispute = { openedBy: deal[role.toLowerCase()].id, reason: 'Не выполнены условия', files: [{ id: 'proof', originalName: 'proof.pdf' }],
        openedAt: '2026-12-11T10:00:00Z', slaDueAt: '2026-12-14T10:00:00Z', status: 'OPEN' }
      return Response.json(state.deal.dispute, { status: 201 })
    },
  })
  open('/deals/deal-1', role)
  fireEvent.click(await screen.findByRole('button', { name: 'Открыть спор' }))
  const reason = screen.getByLabelText('Причина спора')
  const submit = screen.getByRole('button', { name: 'Отправить обращение' })
  fireEvent.change(reason, { target: { value: '  ' } })
  fireEvent.click(submit)
  expect(screen.getByRole('alert').textContent).toBe('Укажите причину спора.')
  expect(calls.some(call => call.method === 'POST')).toBe(false)
  fireEvent.change(reason, { target: { value: ' Не выполнены условия ' } })
  fireEvent.change(screen.getByLabelText(/Материалы спора/), { target: { files: [new File(['test'], 'proof.pdf')] } })
  fireEvent.click(submit)
  expect(await screen.findByText('Спор')).toBeTruthy()
  expect(screen.getByText('Не выполнены условия')).toBeTruthy()
  const initiator = screen.getByText(/Инициатор спора/)
  expect(initiator.closest('dt').textContent).toContain(role === 'CUSTOMER' ? 'Заказчик' : 'Исполнитель')
  const parties = initiator.closest('dl')
  expect(within(parties).getByText('Ирина')).toBeTruthy()
  expect(within(parties).getByText('Анна')).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Скачать proof.pdf' })).toBeTruthy()
  expect(screen.queryByRole('button', { name: /Принять результат|Повторить выплату|Открыть спор/ })).toBeNull()
  expect(posted(calls, '/api/v1/files')[0].options.body.get('purpose')).toBe('DISPUTE')
  expect(JSON.parse(posted(calls, '/api/v1/deals/deal-1/disputes')[0].options.body))
    .toEqual({ reason: 'Не выполнены условия', fileIds: ['proof'] })
})

it('после приёмки можно открыть спор без вложений до отправки выплаты', async () => {
  const calls = serve({ deal: { ...deal, status: 'ACCEPTED' }, payments: [payment('DEPOSIT', 'SUCCEEDED')] }, {
    'POST /api/v1/deals/deal-1/disputes': () => Response.json({
      code: 'PAYOUT_IN_PROGRESS', message: 'Выплата уже отправлена.'
    }, { status: 409 }),
  })
  open('/deals/deal-1')
  fireEvent.click(await screen.findByRole('button', { name: 'Открыть спор' }))
  fireEvent.change(screen.getByLabelText('Причина спора'), { target: { value: 'Ошибка' } })
  fireEvent.click(screen.getByRole('button', { name: 'Отправить обращение' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Выплата уже отправлена.')
  expect(screen.getByLabelText('Причина спора').value).toBe('Ошибка')
  expect(JSON.parse(posted(calls, '/api/v1/deals/deal-1/disputes')[0].options.body).fileIds).toEqual([])
})

const dispute = { id: 'case', dealId: 'deal-1', reason: 'Несоответствие заданию', status: 'OPEN',
  openedAt: '2024-12-13T10:00:00Z', slaDueAt: '2024-12-16T10:00:00Z', files: [{ id: 'proof', originalName: 'proof.pdf' }] }
const resolved = { ...dispute, status: 'RESOLVED', resolution: 'REFUND_TO_CUSTOMER', resolutionComment: 'Нарушены условия',
  resolvedAt: '2024-12-14T10:00:00Z', executionStatus: 'FAILED', executionError: 'Провайдер отклонил возврат.' }

it('администратор видит просроченные споры и отдельно принятые решения с ошибкой исполнения', async () => {
  serve({}, {
    'GET /api/v1/admin/disputes?status=OPEN&page=0&size=20': () => Response.json({ items: [dispute], totalPages: 2 }),
    'GET /api/v1/admin/disputes?status=OPEN&page=1&size=20': () => Response.json({ items: [], totalPages: 2 }),
    'GET /api/v1/admin/disputes?status=RESOLVED&page=0&size=20': () => Response.json({ items: [resolved], totalPages: 1 }),
  })
  open('/admin/disputes', 'ADMIN')
  expect(await screen.findByText(/Срок нарушен/)).toBeTruthy()
  expect(screen.getByRole('link', { name: /Спор от/ }).getAttribute('href')).toBe('/deals/deal-1')
  fireEvent.click(screen.getByRole('button', { name: 'Вперёд' }))
  expect(await screen.findByText('Споров с таким статусом нет.')).toBeTruthy()
  fireEvent.click(screen.getByRole('combobox', { name: 'Статус спора' }))
  fireEvent.click(screen.getByRole('option', { name: 'С решением' }))
  expect(await screen.findByText(/Полный возврат заказчику · Ошибка исполнения/)).toBeTruthy()
  expect(screen.queryByText(/Срок нарушен/)).toBeNull()
})

it('администратор проверяет материалы, обосновывает возврат и повторяет только неудачную операцию', async () => {
  const state = { deal: { ...deal, status: 'DISPUTED', dispute }, payments: [], submissions: [submission] }
  const calls = serve(state, {
    'POST /api/v1/admin/disputes/case/resolve': () => {
      state.deal.dispute = resolved
      return Response.json(resolved)
    },
    'POST /api/v1/admin/disputes/case/retry': () => {
      state.deal.status = 'CANCELLED'
      state.deal.dispute = { ...resolved, executionStatus: 'SUCCEEDED', executionError: null }
      return Response.json(state.deal.dispute)
    },
  })
  open('/deals/deal-1', 'ADMIN')
  expect(await screen.findByRole('button', { name: 'Скачать proof.pdf' })).toBeTruthy()
  expect(await screen.findByText('Готово')).toBeTruthy()
  fireEvent.click(screen.getByRole('combobox', { name: 'Решение по спору' }))
  fireEvent.click(screen.getByRole('option', { name: 'Полный возврат заказчику' }))
  const submit = screen.getByRole('button', { name: 'Сохранить и исполнить решение' })
  fireEvent.click(submit)
  expect(screen.getByRole('alert').textContent).toBe('Обоснуйте решение.')
  fireEvent.change(screen.getByLabelText('Обоснование решения'), { target: { value: ' Нарушены условия ' } })
  fireEvent.click(submit)
  expect(await screen.findByText(/Провайдер отклонил возврат/)).toBeTruthy()
  expect(screen.getByText('Нарушены условия')).toBeTruthy()
  expect(screen.queryByRole('combobox', { name: 'Решение по спору' })).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Повторить исполнение' }))
  expect(await screen.findByText('Решение исполнено')).toBeTruthy()
  expect(screen.getByText('Отменена')).toBeTruthy()
  const decisions = posted(calls, '/api/v1/admin/disputes/case/resolve')
  expect(decisions).toHaveLength(1)
  expect(JSON.parse(decisions[0].options.body)).toEqual({ resolution: 'REFUND_TO_CUSTOMER', comment: 'Нарушены условия' })
  expect(posted(calls, '/api/v1/admin/disputes/case/retry')[0].options.body).toBeUndefined()
})

it.each(['CUSTOMER', 'EXECUTOR'])('%s видит решение и ошибку без возможности повторить возврат', async role => {
  serve({ deal: { ...deal, status: 'DISPUTED', dispute: resolved }, payments: [] })
  open('/deals/deal-1', role)
  expect(await screen.findByText('Полный возврат заказчику')).toBeTruthy()
  expect(screen.getByText('Нарушены условия')).toBeTruthy()
  expect(screen.getByRole('alert').textContent).toMatch(/Провайдер отклонил возврат/)
  expect(screen.queryByRole('button', { name: /Повторить|Сохранить кошелёк|Открыть спор/ })).toBeNull()
  expect(screen.queryByText('Решение исполнено')).toBeNull()
})

it('исполнитель видит решение о выплате и может добавить недостающий кошелёк', async () => {
  const awaiting = { ...resolved, resolution: 'RELEASE_TO_EXECUTOR', executionStatus: 'AWAITING_ACCOUNT', executionError: null }
  serve({ deal: { ...deal, status: 'DISPUTED', dispute: awaiting }, payments: [] })
  open('/deals/deal-1', 'EXECUTOR')
  expect(await screen.findByText('Полная выплата исполнителю')).toBeTruthy()
  expect(screen.getByText('Ожидаем кошелёк исполнителя')).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Сохранить кошелёк' })).toBeTruthy()
})

it('заказчик резервирует оплату и уходит на страницу платёжной системы', async () => {
  const state = { deal, payments: [] }
  const calls = serve(state, {
    'POST /api/v1/deals/deal-1/payments/deposit': () => Response.json({ payment: payment('DEPOSIT', 'PENDING'),
      confirmationUrl: 'http://localhost:3000/deals/deal-1#checkout', deal }),
  })
  open('/deals/deal-1')
  expect(await screen.findByText(/Оплата ещё не зарезервирована/)).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Зарезервировать оплату' }))
  await waitFor(() => expect(window.location.hash).toBe('#checkout'))
  expect(posted(calls, '/api/v1/deals/deal-1/payments/deposit')).toHaveLength(1)
  expect(screen.queryByRole('heading', { name: 'Сдать результат' })).toBeNull()
})

it('после возврата с оплаты сверяет статус и показывает зарезервированную сумму', async () => {
  const state = { deal, payments: [payment('DEPOSIT', 'PENDING')] }
  const calls = serve(state, {
    'POST /api/v1/deals/deal-1/payments/sync': () => {
      state.deal = { ...deal, status: 'IN_PROGRESS', fundedAt: '2026-12-10T10:05:00Z' }
      state.payments = [payment('DEPOSIT', 'SUCCEEDED')]
      return Response.json(state.payments)
    },
  })
  open('/deals/deal-1?payment=return', 'EXECUTOR', 'ann')
  expect(await screen.findByText('Оплата зарезервирована: 125,55 ₽.')).toBeTruthy()
  expect(screen.getByText('В работе')).toBeTruthy()
  expect(screen.getByText('Зарезервировано')).toBeTruthy()
  expect(window.location.search).toBe('')
  expect(posted(calls, '/api/v1/deals/deal-1/payments/sync')).toHaveLength(1)
  expect(screen.queryByRole('button', { name: 'Зарезервировать оплату' })).toBeNull()
})

it('показывает причину неудачной оплаты, ожидающий платёж и ошибку платёжной системы', async () => {
  const state = { deal, payments: [payment('DEPOSIT', 'CANCELED', { failureReason: 'insufficient_funds' })] }
  serve(state, {
    'POST /api/v1/deals/deal-1/payments/deposit': () => Response.json({ code: 'PAYMENT_PROVIDER_UNAVAILABLE' }, { status: 502 }),
    'POST /api/v1/deals/deal-1/payments/sync': () => Response.json(state.payments),
  })
  open('/deals/deal-1')
  expect(await screen.findByText('Оплата не прошла: недостаточно средств. Попробуйте ещё раз.')).toBeTruthy()
  expect(screen.getByText('Не прошла: недостаточно средств')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Зарезервировать оплату' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Платёжная система не ответила. Повторите попытку позже.')

  cleanup()
  state.payments = [payment('DEPOSIT', 'PENDING')]
  open('/deals/deal-1')
  expect(await screen.findByText('Оплата ожидает подтверждения платёжной системы.')).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Перейти к оплате' })).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Проверить статус оплаты' })).toBeTruthy()
})

it('заказчик принимает результат после подтверждения в диалоге', async () => {
  const state = { deal: { ...deal, status: 'IN_REVIEW' }, submissions: [submission], payments: [payment('DEPOSIT', 'SUCCEEDED')] }
  const calls = serve(state, {
    'POST /api/v1/deals/deal-1/accept': () => {
      state.deal = { ...state.deal, status: 'ACCEPTED', acceptedAt: '2026-12-10T11:00:00Z' }
      return Response.json(state.deal)
    },
  })
  open('/deals/deal-1')
  fireEvent.click(await screen.findByRole('button', { name: 'Принять результат' }))
  const dialog = await screen.findByRole('alertdialog')
  expect(within(dialog).getByText(/исполнителю будет выплачено 110,48/)).toBeTruthy()
  fireEvent.click(within(dialog).getByRole('button', { name: 'Принять и выплатить' }))
  expect(await screen.findByText('Принята')).toBeTruthy()
  expect(screen.getByText(/Исполнитель ещё не указал кошелёк/)).toBeTruthy()
  expect(screen.queryByRole('alertdialog')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Запросить доработку' })).toBeNull()
  expect(posted(calls, '/api/v1/deals/deal-1/accept')).toHaveLength(1)
})

it('сообщает заказчику, если принять результат не удалось', async () => {
  serve({ deal: { ...deal, status: 'IN_REVIEW' }, submissions: [submission], payments: [] }, {
    'POST /api/v1/deals/deal-1/accept': () => Response.json({ code: 'INVALID_STATE' }, { status: 409 }),
  })
  open('/deals/deal-1')
  fireEvent.click(await screen.findByRole('button', { name: 'Принять результат' }))
  const dialog = await screen.findByRole('alertdialog')
  fireEvent.click(within(dialog).getByRole('button', { name: 'Принять и выплатить' }))
  expect((await within(dialog).findByRole('alert')).textContent).toBe('Статус сделки изменился. Обновите страницу.')
  fireEvent.click(within(dialog).getByRole('button', { name: 'Не принимать' }))
  expect(screen.queryByRole('alertdialog')).toBeNull()
})

it('исполнитель указывает кошелёк и повторяет выплату после ошибки', async () => {
  const state = { deal: { ...deal, status: 'ACCEPTED' }, payments: [payment('DEPOSIT', 'SUCCEEDED')] }
  const calls = serve(state, {
    'PUT /api/v1/deals/deal-1/payout-account': () => {
      state.deal = { ...state.deal, payoutAccount: '•••6746' }
      state.payments = [payment('PAYOUT', 'CANCELED', { failureReason: 'identification_required' }), ...state.payments]
      return Response.json(state.deal)
    },
    'POST /api/v1/deals/deal-1/payout': () => {
      state.deal = { ...state.deal, status: 'COMPLETED' }
      state.payments = [payment('PAYOUT', 'SUCCEEDED'), ...state.payments]
      return Response.json(state.deal)
    },
  })
  open('/deals/deal-1', 'EXECUTOR', 'ann')
  const field = await screen.findByLabelText('Кошелёк ЮMoney для выплаты')
  fireEvent.change(field, { target: { value: '4100 11' } })
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить кошелёк' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Укажите номер кошелька ЮMoney: от 11 до 20 цифр.')
  expect(posted(calls, '/api/v1/deals/deal-1/payout-account')).toHaveLength(0)

  fireEvent.change(field, { target: { value: '4100 1160 7515 6746' } })
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить кошелёк' }))
  expect(await screen.findByText('Ошибка выплаты: кошелёк получателя не идентифицирован')).toBeTruthy()
  expect(screen.getByText('Сейчас указан кошелёк •••6746.')).toBeTruthy()
  expect(JSON.parse(posted(calls, '/api/v1/deals/deal-1/payout-account')[0].options.body)).toEqual({ account: '4100116075156746' })

  fireEvent.click(screen.getByRole('button', { name: 'Повторить выплату' }))
  expect(await screen.findByText('Выплачено')).toBeTruthy()
  expect(screen.getByText('Завершена')).toBeTruthy()
  expect(screen.queryByLabelText('Кошелёк ЮMoney для выплаты')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Повторить выплату' })).toBeNull()
})

it('заказчик отменяет неоплаченную сделку и видит, если оплата ещё выполняется', async () => {
  const state = { deal, payments: [] }
  const answers = [Response.json({ code: 'PAYMENT_IN_PROGRESS' }, { status: 409 })]
  const calls = serve(state, {
    'POST /api/v1/deals/deal-1/cancel': () => {
      const answer = answers.shift()
      if (answer) {
        return answer
      }
      state.deal = { ...deal, status: 'CANCELLED' }
      return Response.json(state.deal)
    },
  })
  open('/deals/deal-1')
  fireEvent.click(await screen.findByRole('button', { name: 'Отменить сделку' }))
  let dialog = await screen.findByRole('alertdialog')
  expect(within(dialog).getByText(/деньги не списываются/)).toBeTruthy()
  fireEvent.click(within(dialog).getByRole('button', { name: 'Отменить сделку' }))
  expect((await within(dialog).findByRole('alert')).textContent).toMatch(/Оплата ещё выполняется/)
  fireEvent.click(within(dialog).getByRole('button', { name: 'Отменить сделку' }))
  expect(await screen.findByText('Отменена')).toBeTruthy()
  expect(screen.getByText('Сделка отменена.')).toBeTruthy()
  expect(screen.queryByRole('alertdialog')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Зарезервировать оплату' })).toBeNull()
  expect(posted(calls, '/api/v1/deals/deal-1/cancel')).toHaveLength(2)
})

it('стороны согласуют отмену оплаченной сделки, а возврат можно повторить', async () => {
  const state = { deal: { ...deal, status: 'IN_PROGRESS' }, payments: [payment('DEPOSIT', 'SUCCEEDED')] }
  const calls = serve(state, {
    'POST /api/v1/deals/deal-1/cancel': () => {
      state.deal = { ...state.deal, cancelRequestedBy: 'EXECUTOR' }
      return Response.json(state.deal)
    },
    'POST /api/v1/deals/deal-1/cancel/withdraw': () => {
      state.deal = { ...state.deal, cancelRequestedBy: null }
      return Response.json(state.deal)
    },
  })
  open('/deals/deal-1', 'EXECUTOR', 'ann')
  fireEvent.click(await screen.findByRole('button', { name: 'Предложить отмену' }))
  let dialog = await screen.findByRole('alertdialog')
  expect(within(dialog).getByText(/когда заказчик подтвердит отмену.*125,55/)).toBeTruthy()
  fireEvent.click(within(dialog).getByRole('button', { name: 'Предложить отмену' }))
  expect(await screen.findByText(/Вы предложили отменить сделку/)).toBeTruthy()
  expect(screen.getByRole('heading', { name: 'Сдать результат' })).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Отозвать предложение' }))
  expect(await screen.findByRole('button', { name: 'Предложить отмену' })).toBeTruthy()
  expect(posted(calls, '/api/v1/deals/deal-1/cancel/withdraw')).toHaveLength(1)

  cleanup()
  state.deal = { ...state.deal, cancelRequestedBy: 'EXECUTOR' }
  serve(state, {
    'POST /api/v1/deals/deal-1/cancel': () => {
      state.deal = { ...state.deal, cancelAgreedAt: '2026-12-10T12:00:00Z' }
      state.payments = [payment('REFUND', 'CANCELED', { failureReason: 'general_decline' }), ...state.payments]
      return Response.json(state.deal)
    },
  })
  open('/deals/deal-1')
  expect(await screen.findByText('Исполнитель предлагает отменить сделку с полным возвратом оплаты.')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Подтвердить отмену' }))
  dialog = await screen.findByRole('alertdialog')
  fireEvent.click(within(dialog).getByRole('button', { name: 'Подтвердить отмену' }))
  expect(await screen.findByText('Ошибка возврата: платёжная система отклонила операцию')).toBeTruthy()
  expect(screen.getByText(/Стороны согласовали отмену/)).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Повторить возврат' })).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Предложить отмену' })).toBeNull()
})

it('в завершённой сделке показывает операции без действий, ошибка загрузки операций не скрывает сделку', async () => {
  const state = { deal: { ...deal, status: 'COMPLETED' }, payments: [payment('DEPOSIT', 'SUCCEEDED'), payment('PAYOUT', 'SUCCEEDED')] }
  serve(state)
  open('/deals/deal-1', 'EXECUTOR', 'ann')
  expect(await screen.findByText('Выплачено')).toBeTruthy()
  expect(within(screen.getByRole('region', { name: 'Расчёты' })).queryAllByRole('button')).toHaveLength(0)

  cleanup()
  serve({ deal: { ...deal, status: 'IN_PROGRESS' } }, {
    'GET /api/v1/deals/deal-1/payments': () => Response.json({ code: 'ERROR' }, { status: 500 }),
  })
  open('/deals/deal-1')
  expect(await screen.findByText(/Не удалось загрузить операции/)).toBeTruthy()
  expect(screen.getByText('В работе')).toBeTruthy()
})
