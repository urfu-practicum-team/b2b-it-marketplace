// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { clearSession, saveSession } from './auth.js'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  clearSession()
  window.history.replaceState(null, '', '/')
})

it('показывает профили, применяет все выбранные навыки и восстанавливает список при сбросе', async () => {
  const skills = [{ id: 1, name: 'Java' }, { id: 2, name: 'Python' }]
  const executors = [
    { userId: 'one', displayName: 'Анна', experienceYears: 4, hourlyRate: 2500, topSkills: [skills[0]] },
    { userId: 'two', displayName: 'Павел', experienceYears: 1, hourlyRate: 1000, topSkills: [skills[1]] },
  ]
  saveSession({ id: 'customer', role: 'CUSTOMER', fullName: 'Ирина' },
    { accessToken: 'access', expiresIn: 900 })
  window.history.replaceState(null, '', '/executors')
  vi.stubGlobal('fetch', async (path, options) => {
    expect(options.headers.Authorization).toBe('Bearer access')
    if (path === '/api/v1/skills') {
      return Response.json(skills)
    }
    const url = new URL(path, window.location.origin)
    expect(url.pathname).toBe('/api/v1/executors')
    const selected = url.searchParams.get('skillIds')?.split(',').map(Number) ?? []
    const items = url.searchParams.get('skillLevels') === '1:SENIOR' ? [] : executors.filter(executor =>
      selected.every(id => executor.topSkills.some(skill => skill.id === id))
      && executor.experienceYears >= Number(url.searchParams.get('minExperienceYears') ?? 0)
      && executor.hourlyRate <= Number(url.searchParams.get('maxHourlyRate') ?? Infinity))
    return Response.json({ totalPages: 1, totalItems: items.length, items })
  })
  render(<App />)
  expect((await screen.findByRole('link', { name: 'Анна' })).pathname).toBe('/executors/one')
  expect(screen.getByRole('link', { name: 'Павел' }).pathname).toBe('/executors/two')
  fireEvent.click(screen.getByText('Выбрать навыки'))
  fireEvent.click(screen.getByRole('checkbox', { name: 'Java' }))
  await screen.findByRole('link', { name: 'Анна' })
  expect(screen.queryByRole('link', { name: 'Павел' })).toBeNull()
  fireEvent.click(screen.getByRole('radio', { name: 'Senior' }))
  await screen.findByText('По выбранным условиям исполнителей нет.')
  fireEvent.click(screen.getByRole('radio', { name: 'Любой' }))
  await screen.findByRole('link', { name: 'Анна' })
  fireEvent.click(screen.getByRole('checkbox', { name: 'Python' }))
  await screen.findByText('По выбранным условиям исполнителей нет.')
  fireEvent.click(screen.getByRole('button', { name: 'Сбросить фильтры' }))
  expect(await screen.findByRole('link', { name: 'Павел' })).toBeTruthy()
  fireEvent.change(screen.getByRole('textbox', { name: /Опыт работы, от/ }), { target: { value: '3' } })
  expect(await screen.findByRole('link', { name: 'Анна' })).toBeTruthy()
  expect(screen.queryByRole('link', { name: 'Павел' })).toBeNull()
  fireEvent.change(screen.getByRole('textbox', { name: /Ставка в час, до/ }), { target: { value: '2400,50' } })
  await screen.findByText('По выбранным условиям исполнителей нет.')
  fireEvent.click(screen.getByRole('button', { name: 'Сбросить фильтры' }))
  expect(await screen.findByRole('link', { name: 'Павел' })).toBeTruthy()
  expect(screen.getByRole('link', { name: 'Анна' })).toBeTruthy()
})

it('фильтрует по минимальному рейтингу и подтверждённой квалификации', async () => {
  const executors = [
    { userId: 'one', displayName: 'Анна', ratingAvg: 4.5, ratingCount: 2, verificationStatus: 'VERIFIED', topSkills: [] },
    { userId: 'two', displayName: 'Павел', ratingAvg: 4.8, ratingCount: 5, verificationStatus: 'NOT_VERIFIED', topSkills: [] },
    { userId: 'three', displayName: 'Олег', ratingAvg: 0, ratingCount: 0, verificationStatus: 'VERIFIED', topSkills: [] },
  ]
  const queries = []
  saveSession({ id: 'customer', role: 'CUSTOMER', fullName: 'Ирина' }, { accessToken: 'access', expiresIn: 900 })
  window.history.replaceState(null, '', '/executors')
  vi.stubGlobal('fetch', async path => {
    if (path === '/api/v1/skills') {
      return Response.json([])
    }
    const params = new URL(path, window.location.origin).searchParams
    queries.push(params.toString())
    const items = executors.filter(executor => (!params.has('minRating')
        || (executor.ratingCount > 0 && executor.ratingAvg >= Number(params.get('minRating'))))
      && (params.get('verifiedOnly') !== 'true' || executor.verificationStatus === 'VERIFIED'))
    return Response.json({ totalPages: 1, totalItems: items.length, items })
  })
  render(<App />)
  expect(await screen.findByText('Проверен · Рейтинг · 4,5 · 2 отзыва')).toBeTruthy()
  expect(screen.getByText('Рейтинг · 4,8 · 5 отзывов')).toBeTruthy()
  expect(screen.getByText('Проверен · Рейтинг · Нет оценок')).toBeTruthy()

  const rating = screen.getByRole('textbox', { name: /Рейтинг, от/ })
  fireEvent.change(rating, { target: { value: '4,5' } })
  expect(await screen.findByText('Найдено: 2')).toBeTruthy()
  expect(screen.queryByRole('link', { name: 'Олег' })).toBeNull()
  fireEvent.click(screen.getByRole('checkbox', { name: 'Только проверенные' }))
  expect(await screen.findByText('Найдено: 1')).toBeTruthy()
  expect(screen.getByRole('link', { name: 'Анна' })).toBeTruthy()
  expect(queries.at(-1)).toBe('page=0&minRating=4.5&verifiedOnly=true')

  const sent = queries.length
  for (const value of ['5,1', '6', '4,55', '-1', 'пять']) {
    fireEvent.change(rating, { target: { value } })
    expect(screen.getByText('Введите число от 0 до 5, не больше одного знака после запятой.')).toBeTruthy()
    expect(rating.getAttribute('aria-invalid')).toBe('true')
  }
  expect(queries).toHaveLength(sent)

  fireEvent.click(screen.getByRole('button', { name: 'Сбросить фильтры' }))
  expect(await screen.findByText('Найдено: 3')).toBeTruthy()
  expect(rating.value).toBe('')
  expect(screen.getByRole('checkbox', { name: 'Только проверенные' }).checked).toBe(false)
  expect(queries.at(-1)).toBe('page=0')
})
