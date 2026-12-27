export const dealStatuses = {
  PENDING_FUNDING: 'Ожидает оплаты', IN_PROGRESS: 'В работе', IN_REVIEW: 'На приёмке', ACCEPTED: 'Принята',
  COMPLETED: 'Завершена', DISPUTED: 'Спор', CANCELLED: 'Отменена', REFUNDED: 'Возвращена',
}
export const dealHints = {
  PENDING_FUNDING: 'Сделка ждёт резервирования оплаты. До этого исполнитель не приступает к работе.',
  IN_PROGRESS: 'Исполнитель работает над заданием и сдаёт результат на приёмку.',
  IN_REVIEW: 'Результат сдан и ожидает проверки заказчиком.',
  ACCEPTED: 'Результат принят. Сделка завершится, когда платёжная система подтвердит выплату исполнителю.',
  COMPLETED: 'Результат принят, выплата исполнителю подтверждена.',
  CANCELLED: 'Сделка отменена.',
}
export const paymentTypes = { DEPOSIT: 'Резерв оплаты', PAYOUT: 'Выплата исполнителю', REFUND: 'Возврат заказчику' }
export const paymentStatuses = {
  DEPOSIT: { PENDING: 'Ожидает подтверждения', SUCCEEDED: 'Зарезервировано', CANCELED: 'Не прошла' },
  PAYOUT: { PENDING: 'Выполняется', SUCCEEDED: 'Выплачено', CANCELED: 'Ошибка выплаты' },
  REFUND: { PENDING: 'Выполняется', SUCCEEDED: 'Возвращено', CANCELED: 'Ошибка возврата' },
}
const failureReasons = {
  general_decline: 'платёжная система отклонила операцию',
  insufficient_funds: 'недостаточно средств',
  expired_on_confirmation: 'истекло время на оплату',
  canceled_by_merchant: 'операция отменена магазином',
  card_expired: 'истёк срок действия карты',
  fraud_suspected: 'операция заблокирована платёжной системой',
  identification_required: 'кошелёк получателя не идентифицирован',
  rejected_by_payee: 'получатель отклонил перевод',
  one_time_limit_exceeded: 'превышен лимит на одну операцию',
  periodic_limit_exceeded: 'превышен лимит операций за период',
}

export function failureText(reason) {
  return failureReasons[reason] ?? 'причина не указана'
}

export const submissionStatuses = { SUBMITTED: 'Ожидает проверки', ACCEPTED: 'Принят', REVISION_REQUESTED: 'Возвращён на доработку' }

export const money = new Intl.NumberFormat('ru-RU', { style: 'currency', currency: 'RUB', minimumFractionDigits: 0 })
export const percent = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 2 })
const dateFormat = new Intl.DateTimeFormat('ru-RU')
const dateTime = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'short' })

export const maxFileSize = 10 * 1024 * 1024
const maxDealFiles = 20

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

export function validateFiles(files) {
  if (files.length > maxDealFiles) {
    return 'Можно прикрепить не больше ' + maxDealFiles + ' файлов.'
  }
  if (files.some(file => !file.size || file.size > maxFileSize)) {
    return 'Каждый файл должен быть непустым и не больше 10 МБ.'
  }
}

export async function uploadFiles(token, purpose, files, uploaded) {
  const fileIds = []
  for (const file of files) {
    let id = uploaded.get(file)
    if (!id) {
      const body = new FormData()
      body.append('purpose', purpose)
      body.append('file', file)
      const response = await fetch('/api/v1/files', { method: 'POST', headers: { Authorization: 'Bearer ' + token }, body })
      if (!response.ok) {
        throw new Error(String(response.status))
      }
      id = (await response.json()).id
      uploaded.set(file, id)
    }
    fileIds.push(id)
  }
  return fileIds
}
