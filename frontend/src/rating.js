const average = new Intl.NumberFormat('ru-RU', { minimumFractionDigits: 1, maximumFractionDigits: 1 })
const reviewForms = { one: 'отзыв', few: 'отзыва', many: 'отзывов' }
const plural = new Intl.PluralRules('ru-RU')

export function ratingText({ ratingAvg, ratingCount }) {
  return ratingCount ? average.format(ratingAvg) + ' · ' + ratingCount + ' ' + reviewForms[plural.select(ratingCount)] : 'Нет оценок'
}
