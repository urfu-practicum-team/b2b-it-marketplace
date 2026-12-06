const money = new Intl.NumberFormat('ru-RU', { style: 'currency', currency: 'RUB', maximumFractionDigits: 2, minimumFractionDigits: 0 })
const date = new Intl.DateTimeFormat('ru-RU')

function orderBudget(order) {
  if (order.budgetMin == null) {
    return order.budgetMax == null ? 'Не указан' : 'до ' + money.format(order.budgetMax)
  }
  if (order.budgetMax == null) {
    return 'от ' + money.format(order.budgetMin)
  }
  return order.budgetMax === order.budgetMin ? money.format(order.budgetMin) : money.format(order.budgetMin) + ' – ' + money.format(order.budgetMax)
}

export default function OrderTerms({ order }) {
  return <>
    <dl><div><dt>Бюджет</dt><dd>{orderBudget(order)}</dd></div>
      <div><dt>Срок выполнения</dt><dd>{order.deadlineAt ? date.format(new Date(order.deadlineAt + 'T12:00:00')) : 'Не указан'}</dd></div></dl>
    {order.skills.length > 0 && <ul className="catalog-tags" aria-label="Навыки">{order.skills.map(skill => <li key={skill.id}>{skill.name}</li>)}</ul>}
  </>
}
