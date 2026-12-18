export const dealStatuses = {
  PENDING_FUNDING: 'Ожидает оплаты', IN_PROGRESS: 'В работе', IN_REVIEW: 'На приёмке', ACCEPTED: 'Принята',
  COMPLETED: 'Завершена', DISPUTED: 'Спор', CANCELLED: 'Отменена', REFUNDED: 'Возвращена',
}
export const dealHints = {
  PENDING_FUNDING: 'Сделка ждёт резервирования оплаты. До этого исполнитель не приступает к работе.',
  IN_PROGRESS: 'Исполнитель работает над заданием и сдаёт результат на приёмку.',
  IN_REVIEW: 'Результат сдан и ожидает проверки заказчиком.',
}
export const submissionStatuses = { SUBMITTED: 'Ожидает проверки', ACCEPTED: 'Принят', REVISION_REQUESTED: 'Возвращён на доработку' }

export const money = new Intl.NumberFormat('ru-RU', { style: 'currency', currency: 'RUB', minimumFractionDigits: 0 })
export const percent = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 2 })
const dateFormat = new Intl.DateTimeFormat('ru-RU')
const dateTime = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'short' })

export const maxFileSize = 10 * 1024 * 1024
export const maxResultFiles = 20

export function formatDate(day) {
  return dateFormat.format(new Date(day + 'T00:00:00'))
}

export function formatDateTime(instant) {
  return dateTime.format(new Date(instant))
}

export async function send(token, path, method, body) {
  const headers = { Authorization: 'Bearer ' + token }
  const options = { method, headers }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    options.body = JSON.stringify(body)
  }
  const response = await fetch('/api/v1' + path, options)
  const data = await response.json().catch(() => ({}))
  return { ok: response.ok, status: response.status, data }
}
