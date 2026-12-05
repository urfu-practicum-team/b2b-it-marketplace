// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { saveSession } from './auth.js'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  sessionStorage.clear()
  window.history.replaceState(null, '', '/')
})

it('показывает профили, применяет все выбранные навыки и восстанавливает список при сбросе', async () => {
  const skills = [{ id: 1, name: 'Java' }, { id: 2, name: 'Python' }]
  const executors = [
    { userId: 'one', displayName: 'Анна', experienceYears: 4, hourlyRate: 2500, topSkills: [skills[0]] },
    { userId: 'two', displayName: 'Павел', experienceYears: 1, hourlyRate: 1000, topSkills: [skills[1]] },
  ]
  saveSession({ id: 'customer', role: 'CUSTOMER', fullName: 'Ирина' },
    { accessToken: 'access', refreshToken: 'refresh', expiresIn: 900 })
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
