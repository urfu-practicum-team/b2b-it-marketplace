// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { mockAuthServer } from './__tests__/mockAuthServer.js'
import { clearSession, saveSession } from './auth.js'

const user = { id: 'dcb98d39-0e22-420e-bd47-ab053b233a8d', fullName: 'Анна', role: 'EXECUTOR' }
const tokens = { accessToken: 'access', expiresIn: 900 }
const skill = { id: 2, name: 'Java', category: 'Backend' }
const executor = { userId: user.id, displayName: 'Анна', availability: 'AVAILABLE', skills: [] }

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  clearSession()
  window.history.replaceState(null, '', '/')
})

const noReviews = { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }

function servePublicProfile(profile) {
  vi.stubGlobal('fetch', async url => Response.json(url.includes('/reviews') ? noReviews : profile))
}

function openProfile(role, request) {
  saveSession({ ...user, role }, tokens)
  window.history.replaceState(null, '', '/profile')
  vi.stubGlobal('fetch', request)
  return render(<App />)
}

function change(label, value) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
}

it('загружает профиль заказчика, сохраняет компанию и повторно показывает сохранённое', async () => {
  let profile = { jobTitle: null, company: null }
  const request = vi.fn(async (path, options) => {
    expect(path).toBe('/api/v1/customers/me')
    expect(options.headers.Authorization).toBe('Bearer access')
    if (options.method === 'PUT') profile = JSON.parse(options.body)
    return Response.json(profile)
  })
  const page = openProfile('CUSTOMER', request)
  await screen.findByLabelText('Должность')
  change('Должность', 'Руководитель')
  change('ИНН', '1234567890')
  expect(screen.getByLabelText('Название компании').required).toBe(true)
  change('Название компании', 'Байт')
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить профиль' }))
  expect(await screen.findByText('Профиль сохранён.')).toBeTruthy()
  expect(profile).toEqual({ jobTitle: 'Руководитель', company: { name: 'Байт', inn: '1234567890', description: null, website: null } })

  page.unmount()
  render(<App />)
  expect((await screen.findByLabelText('Должность')).value).toBe('Руководитель')
  expect(screen.getByLabelText('ИНН').value).toBe('1234567890')
})

it.each([
  ['example.ru', 'https://example.ru'],
  ['www.example.ru/team', 'https://www.example.ru/team'],
  ['http://example.ru:8080/team?a=1#contact', 'http://example.ru:8080/team?a=1#contact'],
  ['https://example.ru/docs', 'https://example.ru/docs'],
  ['', null],
])('сохраняет сайт компании «%s» и показывает итоговый адрес', async (input, expected) => {
  let profile = { company: { name: 'Байт', website: 'https://old.example.ru' } }
  const request = vi.fn(async (url, options) => {
    if (options.method === 'PUT') profile = JSON.parse(options.body)
    return Response.json(profile)
  })
  openProfile('CUSTOMER', request)
  await screen.findByLabelText('Сайт')
  change('Сайт', input)
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить профиль' }))
  expect(await screen.findByText('Профиль сохранён.')).toBeTruthy()
  expect(profile.company.website).toBe(expected)
  expect(screen.getByLabelText('Сайт').value).toBe(expected ?? '')
})

it.each(['что-то', 'ftp://example.ru', 'https://', 'www.example.ru/с пробелом', 'https:///path'])(
  'подсказывает, как исправить адрес «%s», и сохраняет введённые поля', async input => {
    const request = vi.fn(async () => Response.json({ company: { name: 'Байт' } }))
    openProfile('CUSTOMER', request)
    await screen.findByLabelText('Сайт')
    change('Сайт', input)
    change('Должность', 'Директор')
    fireEvent.click(screen.getByRole('button', { name: 'Сохранить профиль' }))
    expect((await screen.findByRole('alert')).textContent).toMatch(/пример example.ru/)
    expect(screen.getByLabelText('Сайт').value).toBe(input)
    expect(screen.getByLabelText('Должность').value).toBe('Директор')
    expect(request).toHaveBeenCalledTimes(1)
    change('Сайт', 'example.ru')
    expect(screen.queryByRole('alert')).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Сохранить профиль' }))
    expect(await screen.findByText('Профиль сохранён.')).toBeTruthy()
  },
)

it('сохраняет сведения и навыки отдельно и позволяет повторить сохранение навыков после сбоя', async () => {
  const writes = []
  let failed = false
  const request = vi.fn(async (path, options) => {
    if (options.method !== 'PUT') return Response.json(path.endsWith('/skills') ? [skill] : executor)
    writes.push([path, JSON.parse(options.body)])
    if (path.endsWith('/skills') && !failed) {
      failed = true
      return new Response(null, { status: 503 })
    }
    return Response.json({})
  })
  openProfile('EXECUTOR', request)
  await screen.findByLabelText('Специализация')
  change('Специализация', 'Разработчик')
  change('Опыт, лет', '5')
  fireEvent.click(screen.getByRole('button', { name: 'Добавить навык' }))
  change('Навык', '2')
  change('Уровень', 'SENIOR')
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить профиль' }))
  expect(await screen.findByText('Профиль сохранён.')).toBeTruthy()
  expect(writes).toEqual([['/api/v1/executors/me', expect.objectContaining({ headline: 'Разработчик', experienceYears: 5 })]])

  const saveSkills = screen.getByRole('button', { name: 'Добавить' })
  fireEvent.click(saveSkills)
  expect(await screen.findByRole('alert')).toBeTruthy()
  expect(screen.getByLabelText('Уровень').value).toBe('SENIOR')
  fireEvent.click(saveSkills)
  expect(await screen.findByText('Навыки сохранены.')).toBeTruthy()
  expect(writes.slice(1)).toEqual(Array(2).fill(['/api/v1/executors/me/skills', [{ skillId: 2, level: 'SENIOR' }]]))
  fireEvent.click(screen.getByRole('button', { name: 'Java · Senior' }))
  change('Уровень', 'MIDDLE')
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить уровень' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Java · Middle' }))
  fireEvent.click(screen.getByRole('button', { name: 'Удалить навык' }))
  expect(await screen.findByText('Навыки сохранены.')).toBeTruthy()
  expect(writes.at(-1)).toEqual(['/api/v1/executors/me/skills', []])
})

const savedSkills = [
  { skill: { id: 3, name: 'SQL' }, level: 'SENIOR', yearsExperience: 8 },
  { skill, level: 'MIDDLE', yearsExperience: 3 },
  { skill: { id: 9, name: 'Git' }, level: 'JUNIOR', yearsExperience: null },
]

function tagsInOrder() {
  return screen.getAllByRole('listitem').map(item => within(item).getByRole('button', { name: / · / }).textContent)
}

it('перемещает навык с клавиатуры и сохраняет уровни и опыт всех навыков', async () => {
  let body
  const request = vi.fn(async (url, options) => {
    if (options.method === 'PUT') {
      body = JSON.parse(options.body)
      return Response.json([])
    }
    return Response.json(url.endsWith('/skills') ? savedSkills.map(row => row.skill) : { ...executor, skills: savedSkills })
  })
  openProfile('EXECUTOR', request)
  const handle = await screen.findByRole('button', { name: 'Переместить навык SQL' })
  handle.focus()
  fireEvent.keyDown(handle, { key: 'ArrowLeft' })
  expect(body).toBeUndefined()
  fireEvent.keyDown(handle, { key: 'ArrowRight' })
  expect(await screen.findByText('Порядок навыков сохранён.')).toBeTruthy()
  expect(body).toEqual([
    { skillId: 2, level: 'MIDDLE', yearsExperience: 3 },
    { skillId: 3, level: 'SENIOR', yearsExperience: 8 },
    { skillId: 9, level: 'JUNIOR', yearsExperience: null },
  ])
  expect(tagsInOrder()).toEqual(['Java · Middle', 'SQL · Senior', 'Git · Junior'])
  expect(document.activeElement).toBe(handle)
  fireEvent.click(screen.getByRole('button', { name: 'SQL · Senior' }))
  expect(await screen.findByRole('form', { name: 'Изменение навыка' })).toBeTruthy()
})

it('сохраняет один раз при отпускании ручки и отменяет перетаскивание при pointercancel', async () => {
  let writes = 0
  openProfile('EXECUTOR', async (url, options) => {
    if (options.method === 'PUT') {
      writes++
      return Response.json([])
    }
    return Response.json(url.endsWith('/skills') ? savedSkills.map(row => row.skill) : { ...executor, skills: savedSkills })
  })
  const handle = await screen.findByRole('button', { name: 'Переместить навык SQL' })
  handle.setPointerCapture = vi.fn()
  const destination = screen.getByRole('button', { name: 'Git · Junior' })
  const hitTest = Object.getOwnPropertyDescriptor(document, 'elementFromPoint')
  Object.defineProperty(document, 'elementFromPoint', { configurable: true, value: () => destination })
  function pointer(type, x) {
    const event = new MouseEvent(type, { bubbles: true, button: 0, clientX: x, clientY: 20 })
    Object.defineProperties(event, { isPrimary: { value: true }, pointerId: { value: 5 } })
    fireEvent(handle, event)
  }
  try {
    pointer('pointerdown', 10)
    pointer('pointermove', 210)
    pointer('pointercancel', 210)
    expect(writes).toBe(0)
    pointer('pointerdown', 10)
    pointer('pointermove', 210)
    expect(writes).toBe(0)
    pointer('pointerup', 210)
    expect(await screen.findByText('Порядок навыков сохранён.')).toBeTruthy()
    expect(writes).toBe(1)
    expect(tagsInOrder()).toEqual(['Java · Middle', 'Git · Junior', 'SQL · Senior'])
    expect(screen.queryByRole('form', { name: 'Изменение навыка' })).toBeNull()
  } finally {
    if (hitTest) Object.defineProperty(document, 'elementFromPoint', hitTest)
    else delete document.elementFromPoint
  }
})

it('после отказа сохранить порядок возвращает навыки, повторно прочитанные с сервера', async () => {
  const updated = [savedSkills[2], savedSkills[0], savedSkills[1]]
  let failed = false
  openProfile('EXECUTOR', async (url, options) => {
    if (options.method === 'PUT') {
      failed = true
      return new Response(null, { status: 503 })
    }
    return Response.json(url.endsWith('/skills') ? savedSkills.map(row => row.skill) :
      { ...executor, skills: failed ? updated : savedSkills })
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Переместить навык SQL' }))
  fireEvent.click(screen.getByRole('button', { name: 'Позже' }))
  expect((await screen.findByRole('alert')).textContent).toMatch(/порядок навыков с сервера/)
  expect(tagsInOrder()).toEqual(['Git · Junior', 'SQL · Senior', 'Java · Middle'])
})

it('отображает в публичном профиле навыки в порядке API', async () => {
  saveSession({ ...user, role: 'CUSTOMER' }, tokens)
  window.history.replaceState(null, '', '/executors/' + user.id)
  servePublicProfile({ ...executor, skills: savedSkills })
  render(<App />)
  const article = await screen.findByRole('article')
  expect(within(article).getAllByRole('listitem').map(item => item.textContent))
    .toEqual(['SQL · Senior', 'Java · Middle', 'Git · Junior'])
  expect(within(article).queryByRole('button')).toBeNull()
})

it('после входа по ссылке открывает заказчику публичную карточку с навыками', async () => {
  window.history.replaceState(null, '', '/executors/' + user.id)
  const request = vi.fn()
    .mockResolvedValueOnce(Response.json({ tokens, user: { ...user, id: 'customer', role: 'CUSTOMER' } }))
    .mockResolvedValueOnce(Response.json({ ...executor, headline: 'Инженер', bio: 'Разработка API', experienceYears: 3,
      university: 'Скрытый вуз', isStudent: false,
      skills: [{ skill, level: 'MIDDLE' }] }))
    .mockResolvedValueOnce(Response.json(noReviews))
  mockAuthServer(request)
  render(<App />)
  await screen.findByRole('heading', { name: 'Вход' })
  change('Email', 'customer@example.test')
  change('Пароль', 'password')
  fireEvent.click(screen.getByRole('button', { name: 'Войти' }))
  const profile = await screen.findByRole('article')
  expect(within(profile).getByText('Инженер')).toBeTruthy()
  expect(within(profile).getByText('Разработка API')).toBeTruthy()
  expect(within(profile).getByText('Java · Middle')).toBeTruthy()
  expect(within(profile).getByText('3 года')).toBeTruthy()
  expect(within(profile).queryByRole('button')).toBeNull()
  expect(within(profile).queryByText('Скрытый вуз')).toBeNull()
  expect(screen.queryByRole('form')).toBeNull()
  expect(window.location.pathname).toBe('/executors/' + user.id)
  expect(request).toHaveBeenCalledWith('/api/v1/executors/' + user.id, expect.objectContaining({
    headers: { Authorization: 'Bearer access' },
  }))
})

it('повторяет загрузку, если профиль временно недоступен', async () => {
  const request = vi.fn().mockRejectedValueOnce(new TypeError('offline'))
    .mockResolvedValueOnce(Response.json({ jobTitle: 'Директор' }))
  openProfile('CUSTOMER', request)
  expect(await screen.findByRole('alert')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Повторить загрузку' }))
  expect((await screen.findByLabelText('Должность')).value).toBe('Директор')
})

it('сохраняет вуз прежнего профиля и введённый текст при переключении признака студента', async () => {
  let saved
  const request = vi.fn(async (url, options) => {
    if (options.method === 'PUT') saved = JSON.parse(options.body)
    return Response.json(url.endsWith('/skills') ? [] : { ...executor, university: 'УрФУ', isStudent: false })
  })
  openProfile('EXECUTOR', request)
  const student = await screen.findByLabelText('Я учусь в вузе')
  expect(screen.queryByLabelText('Вуз')).toBeNull()
  change('Ставка в час, ₽', '2800')
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить профиль' }))
  expect(await screen.findByText('Профиль сохранён.')).toBeTruthy()
  expect(saved).toMatchObject({ university: 'УрФУ', isStudent: false, hourlyRate: 2800 })
  fireEvent.click(student)
  expect(screen.getByLabelText('Вуз').value).toBe('УрФУ')
  change('Вуз', 'ИТМО')
  fireEvent.click(student)
  fireEvent.click(student)
  expect(screen.getByLabelText('Вуз').value).toBe('ИТМО')
  fireEvent.click(screen.getByRole('button', { name: 'Сохранить профиль' }))
  expect(await screen.findByText('Профиль сохранён.')).toBeTruthy()
  expect(saved).toMatchObject({ university: 'ИТМО', isStudent: true })
})

it('копирует ссылку на публичный профиль и даёт её для ручного копирования при отказе', async () => {
  const writeText = vi.fn().mockResolvedValueOnce(undefined).mockRejectedValueOnce(new Error('denied'))
  vi.stubGlobal('navigator', Object.create(navigator, { clipboard: { value: { writeText } } }))
  openProfile('EXECUTOR', async url => Response.json(url.endsWith('/skills') ? [] : executor))
  const copy = await screen.findByRole('button', { name: 'Скопировать ссылку на профиль' })
  const link = screen.getByRole('link', { name: 'Открыть публичный профиль' })
  fireEvent.click(copy)
  expect(await screen.findByText('Ссылка скопирована.')).toBeTruthy()
  expect(writeText).toHaveBeenCalledWith(link.href)
  expect(link.pathname).toBe('/executors/' + user.id)
  fireEvent.click(copy)
  expect((await screen.findByLabelText('Скопируйте ссылку вручную')).value).toBe(link.href)
})

it('открывает навигацию в шапке и возвращает фокус по Escape', async () => {
  openProfile('CUSTOMER', async () => Response.json({ company: null }))
  await screen.findByLabelText('Должность')
  const trigger = screen.getByRole('button', { name: /Меню аккаунта/ })
  fireEvent.click(trigger)
  const nav = screen.getByRole('navigation', { name: 'Аккаунт' })
  expect(within(nav).queryByRole('link', { name: 'Личный кабинет' })).toBeNull()
  expect(within(nav).getByRole('link', { name: 'Мой профиль' }).getAttribute('aria-current')).toBe('page')
  expect(within(nav).getByRole('button', { name: 'Выйти' })).toBeTruthy()
  fireEvent.keyDown(nav, { key: 'Escape' })
  expect(screen.queryByRole('navigation')).toBeNull()
  expect(document.activeElement).toBe(trigger)
})

it.each([[0, 'лет'], [1, 'год'], [4, 'года'], [11, 'лет'], [21, 'год']])(
  'склоняет единицу опыта для %i', async (years, word) => {
    saveSession(user, tokens)
    window.history.replaceState(null, '', '/executors/' + user.id)
    servePublicProfile({ ...executor, experienceYears: years })
    render(<App />)
    expect(await screen.findByText(years + ' ' + word)).toBeTruthy()
  },
)
