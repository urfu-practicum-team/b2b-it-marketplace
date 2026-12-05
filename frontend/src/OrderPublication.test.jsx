// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import OrderPublication from './OrderPublication.jsx'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

function change(label, value) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
}

it('сохраняет форму при потере ответа и показывает подтверждение после успешной публикации', async () => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date(2028, 1, 27, 12))
  const request = vi.fn().mockRejectedValueOnce(new Error('Connection interrupted'))
    .mockResolvedValueOnce(Response.json({ id: 'order-1', status: 'PUBLISHED' }, { status: 201 }))
  const saved = vi.fn()
  vi.stubGlobal('fetch', request)
  render(<OrderPublication token="access" onSaved={saved} />)
  change('Название задания', 'Интеграция')
  change('Описание задания', 'Подключить магазин')
  change('Бюджет, ₽', '-1')
  change('Условия приёмки', 'Заказ поступает на склад')
  fireEvent.click(screen.getByText('Опубликовать задание'))
  expect(screen.getAllByText('Заполните поле.')).toHaveLength(2)
  expect(screen.getByText(/Введите положительную сумму/)).toBeTruthy()
  expect(request).not.toHaveBeenCalled()
  const category = screen.getByRole('combobox', { name: 'Категория' })
  fireEvent.keyDown(category, { key: 'ArrowDown' })
  expect(screen.getAllByRole('option').map(option => option.textContent)).toEqual([
    'Разработка сайтов', 'Интеграции и автоматизация', 'Данные и аналитика', 'Инфраструктура', 'Тестирование', 'Другое',
  ])
  fireEvent.keyDown(category, { key: 'End' })
  fireEvent.keyDown(category, { key: 'Escape' })
  expect(category.textContent).toBe('Выберите категорию')
  fireEvent.keyDown(category, { key: 'Home' })
  fireEvent.keyDown(category, { key: 'ArrowDown' })
  fireEvent.keyDown(category, { key: 'Enter' })
  expect(category.textContent).toBe('Интеграции и автоматизация')
  fireEvent.click(screen.getByRole('button', { name: /Срок выполнения/ }))
  fireEvent.click(screen.getByRole('button', { name: /29 февраля 2028/ }))
  change('Бюджет, ₽', '150.50')
  fireEvent.click(screen.getByText('Опубликовать задание'))
  expect((await screen.findByRole('alert')).textContent).toContain('Задание могло быть опубликовано')
  expect(request).toHaveBeenCalledTimes(1)
  expect(screen.getByLabelText('Название задания').value).toBe('Интеграция')
  expect(screen.queryByText('Задание опубликовано')).toBeNull()
  fireEvent.click(screen.getByText('Опубликовать задание'))
  await vi.waitFor(() => expect(saved).toHaveBeenCalledWith({ id: 'order-1', text: 'Только что опубликовано' }))
  expect(JSON.parse(request.mock.calls[0][1].body)).toEqual({ title: 'Интеграция', category: 'Интеграции и автоматизация',
    description: 'Подключить магазин', acceptanceCriteria: 'Заказ поступает на склад',
    budgetMin: 150.5, budgetMax: 150.5, deadlineAt: '2028-02-29', skillIds: [], ndaRequired: false })
  expect(request.mock.calls.map(([url]) => url)).toEqual(['/api/v1/orders', '/api/v1/orders'])
})

it('выбирает будущий срок клавиатурой, сохраняет понедельник первым днём недели и возвращает фокус', () => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date(2028, 1, 27, 12))
  render(<OrderPublication token="access" />)
  const trigger = screen.getByRole('button', { name: /Срок выполнения/ })
  fireEvent.click(trigger)
  expect(screen.getAllByRole('columnheader')[0].textContent).toBe('Пн')
  expect(screen.getByRole('button', { name: /^27 февраля/ }).disabled).toBe(true)
  expect(screen.getByRole('button', { name: 'Предыдущий месяц' }).disabled).toBe(true)
  expect(document.activeElement.getAttribute('aria-label')).toMatch(/^28 февраля/)
  fireEvent.keyDown(document.activeElement, { key: 'ArrowLeft' })
  expect(document.activeElement.getAttribute('aria-label')).toMatch(/^28 февраля/)
  fireEvent.keyDown(document.activeElement, { key: 'ArrowRight' })
  expect(document.activeElement.getAttribute('aria-label')).toMatch(/^29 февраля/)
  fireEvent.keyDown(document.activeElement, { key: 'ArrowRight' })
  expect(document.activeElement.getAttribute('aria-label')).toMatch(/^1 марта/)
  fireEvent.keyDown(document.activeElement, { key: 'Escape' })
  expect(screen.queryByRole('dialog')).toBeNull()
  expect(document.activeElement).toBe(trigger)
  fireEvent.click(trigger)
  fireEvent.click(screen.getByRole('button', { name: 'Следующий месяц' }))
  expect(screen.getByRole('grid').getAttribute('aria-labelledby')).toBe('deadlineAt-month')
  fireEvent.click(screen.getByRole('button', { name: /^3 марта/ }))
  expect(trigger.textContent).toBe('03.03.2028')
  expect(document.activeElement).toBe(trigger)
  fireEvent.click(trigger)
  fireEvent.pointerDown(screen.getByLabelText('Название задания'))
  expect(screen.queryByRole('dialog')).toBeNull()
  expect(trigger.textContent).toBe('03.03.2028')
})
