// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import Portfolio from './Portfolio.jsx'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it('сохраняет форму при сбое записи и публикует только загруженный файл', async () => {
  const metadata = { id: 'asset', originalName: 'пример.txt' }
  const request = vi.fn().mockResolvedValueOnce(new Response('', { status: 500 }))
    .mockResolvedValueOnce(Response.json(metadata))
    .mockResolvedValueOnce(Response.json({ id: 'work', title: 'Пример', files: [metadata] }))
  vi.stubGlobal('fetch', request)
  render(<Portfolio initialItems={[]} token="access" editable />)
  fireEvent.click(screen.getByText('Добавить работу'))
  const title = screen.getByLabelText('Название работы')
  fireEvent.change(title, { target: { value: 'Пример' } })
  const file = new File(['Текст'], 'пример.txt')
  fireEvent.change(screen.getByLabelText('Прикрепить файл'), { target: { files: [file] } })
  fireEvent.submit(title.form)
  expect((await screen.findByRole('alert')).textContent).toMatch(/загрузить файл/)
  expect(request).toHaveBeenCalledTimes(1)
  expect(title.value).toBe('Пример')
  fireEvent.submit(title.form)
  await screen.findByText('Работа сохранена.')
  const upload = request.mock.calls[1][1]
  expect(upload.body.get('purpose')).toBe('PORTFOLIO')
  expect(upload.body.get('file').name).toBe('пример.txt')
  expect(JSON.parse(request.mock.calls[2][1].body)).toEqual({ title: 'Пример', projectUrl: null, fileIds: ['asset'] })
  expect(screen.getByRole('heading', { name: 'Пример' })).toBeTruthy()
  expect(screen.queryByRole('link')).toBeNull()
  expect(screen.getByRole('button', { name: 'Скачать пример.txt' })).toBeTruthy()
})

it('сохраняет вложение при редактировании названия', async () => {
  const item = { id: 'work', title: 'Проект', files: [{ id: 'asset', originalName: 'a.txt' }] }
  const request = vi.fn().mockResolvedValue(Response.json({ ...item, title: 'Обновлено' }))
  vi.stubGlobal('fetch', request)
  render(<Portfolio initialItems={[item]} token="access" editable />)
  fireEvent.click(screen.getByText('Редактировать работу'))
  const title = screen.getByLabelText('Название работы')
  fireEvent.change(title, { target: { value: 'Обновлено' } })
  fireEvent.submit(title.form)
  await screen.findByText('Работа сохранена.')
  expect(request.mock.calls[0][0]).toBe('/api/v1/executors/me/portfolio/work')
  expect(JSON.parse(request.mock.calls[0][1].body)).toMatchObject({ title: 'Обновлено', fileIds: ['asset'] })
})

it('заменяет вложение ссылкой и показывает работу без раскрытия', async () => {
  const item = { id: 'work', title: 'Пример проекта', description: 'Документация', files: [{ id: 'old', originalName: 'old.pdf' }] }
  const projectUrl = 'https://github.com/example/demo'
  const request = vi.fn().mockResolvedValue(Response.json({ ...item, projectUrl, files: [] }))
  vi.stubGlobal('fetch', request)
  render(<Portfolio initialItems={[item]} token="access" editable />)
  fireEvent.click(screen.getByText('Редактировать работу'))
  fireEvent.click(screen.getByRole('button', { name: 'Убрать old.pdf' }))
  const url = screen.getByLabelText('Ссылка на проект')
  fireEvent.submit(url.form)
  expect((await screen.findByRole('alert')).textContent).toMatch(/ссылку на проект или прикрепите файл/)
  expect(request).not.toHaveBeenCalled()
  fireEvent.change(url, { target: { value: 'github.com/example/demo' } })
  fireEvent.submit(url.form)
  const link = await screen.findByRole('link', { name: item.title })
  expect(link.href).toBe(projectUrl)
  expect(link.closest('h3')).toBeTruthy()
  expect(link.querySelector('[aria-hidden="true"]').textContent.trim()).toBe('↗')
  expect(screen.getByText('Документация')).toBeTruthy()
  expect(JSON.parse(request.mock.calls[0][1].body)).toMatchObject({ projectUrl, fileIds: [] })
  expect(screen.queryByRole('button', { name: 'Скачать old.pdf' })).toBeNull()
})

it.each([
  ['www.yandex.ru', 'https://www.yandex.ru'],
  ['yandex.ru', 'https://yandex.ru'],
  ['http://yandex.ru/path', 'http://yandex.ru/path'],
  ['https://yandex.ru/path', 'https://yandex.ru/path'],
])('публикует проект с адресом %s', async (input, projectUrl) => {
  const request = vi.fn().mockResolvedValue(Response.json({ id: 'work', title: 'Сайт', projectUrl, files: [] }))
  vi.stubGlobal('fetch', request)
  render(<Portfolio initialItems={[]} token="access" editable />)
  fireEvent.click(screen.getByText('Добавить работу'))
  fireEvent.change(screen.getByLabelText('Название работы'), { target: { value: 'Сайт' } })
  const url = screen.getByLabelText('Ссылка на проект')
  fireEvent.change(url, { target: { value: input } })
  fireEvent.submit(url.form)
  await screen.findByRole('link', { name: 'Сайт' })
  expect(JSON.parse(request.mock.calls[0][1].body).projectUrl).toBe(projectUrl)
})

it.each(['ftp://example.com', 'javascript:alert(1)', 'https:///missing', 'www..ru', 'без адреса'])(
  'показывает ошибку у поля для адреса %s', input => {
    const request = vi.fn()
    vi.stubGlobal('fetch', request)
    render(<Portfolio initialItems={[]} token="access" editable />)
    fireEvent.click(screen.getByText('Добавить работу'))
    const url = screen.getByLabelText('Ссылка на проект')
    fireEvent.change(url, { target: { value: input } })
    fireEvent.submit(url.form)
    expect(request).not.toHaveBeenCalled()
    expect(document.activeElement).toBe(url)
    expect(document.getElementById(url.getAttribute('aria-describedby')).textContent).toContain('github.com/user/repo')
  },
)
