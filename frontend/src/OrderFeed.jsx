import { useState } from 'react'
import { orderCategories } from './orderCategories.js'
import useOrderResource from './useOrderResource.js'
import OrderSelect from './OrderSelect.jsx'
import OrderSkills from './OrderSkills.jsx'
import OrderTerms from './OrderTerms.jsx'

const categories = [{ value: '', label: 'Все категории' }, ...orderCategories.map(label => ({ value: label, label }))]
const sorting = [
  { value: 'publishedAt,desc', label: 'Сначала новые' },
  { value: 'budgetMax,desc', label: 'Сначала большой бюджет' },
  { value: 'deadlineAt,asc', label: 'Сначала ближайший срок' },
]
const initialFilters = { q: '', category: '', skills: [], budgetFrom: '', budgetTo: '' }
const amountPattern = /^\d{1,12}([.,]\d{0,2})?$/
const countFormat = new Intl.NumberFormat('ru-RU')

function BudgetField({ id, label, value, onChange, error }) {
  return <div className="catalog-field">
    <label htmlFor={id}>{label}</label>
    <div className="catalog-number">
      <input id={id} inputMode="decimal" value={value} placeholder="Любой" aria-invalid={Boolean(error)}
        aria-describedby={error ? id + '-error' : undefined} onChange={event => onChange(event.target.value)} />
      <span aria-hidden="true">₽</span>
    </div>
    {error && <span className="registration-error" id={id + '-error'}>{error}</span>}
  </div>
}

export default function OrderFeed({ token, notice, refreshError, retryRefresh }) {
  const [filters, setFilters] = useState(initialFilters)
  const [sort, setSort] = useState(sorting[0].value)
  const [mobileFilters, setMobileFilters] = useState(false)
  const [page, setPage] = useState(0)
  const [attempt, setAttempt] = useState(0)
  const { q, category, skills, budgetFrom, budgetTo } = filters
  const filterCount = Number(Boolean(category)) + skills.length + Number(Boolean(budgetFrom)) + Number(Boolean(budgetTo))
  const filtered = Boolean(q.trim()) || filterCount > 0
  const query = new URLSearchParams({ page })
  if (q.trim()) {
    query.set('q', q.trim())
  }
  if (category) {
    query.set('category', category)
  }
  if (skills.length) {
    query.set('skillIds', skills.map(skill => skill.id).join(','))
  }
  if (sort !== sorting[0].value) {
    query.set('sort', sort)
  }
  const budgetErrors = {}
  for (const field of ['budgetFrom', 'budgetTo']) {
    const value = filters[field]
    if (value && !amountPattern.test(value)) {
      budgetErrors[field] = 'Введите сумму от 0 до 999 999 999 999,99 ₽.'
    } else if (value) {
      query.set(field, String(Number(value.replace(',', '.'))))
    }
  }
  if (query.has('budgetFrom') && query.has('budgetTo') && Number(query.get('budgetFrom')) > Number(query.get('budgetTo'))) {
    budgetErrors.budgetTo = 'Верхняя граница бюджета ниже нижней.'
  }
  const invalid = Object.keys(budgetErrors).length > 0
  const result = useOrderResource(invalid ? null : '/orders?' + query, token, attempt)
  const data = token && result?.data

  function update(field, value) {
    setFilters(current => ({ ...current, [field]: value }))
    setPage(0)
  }

  function reset() {
    setFilters(initialFilters)
    setPage(0)
  }

  return <main className="catalog-main order-feed">
    <h1>Поиск заданий</h1>
    {notice && <p role="alert">{notice}</p>}
    <div className="catalog-columns">
      <aside className="catalog-filter" aria-label="Фильтры поиска">
        <h2 className="catalog-filter-title">Фильтры</h2>
        <button type="button" className="catalog-mobile-toggle" aria-expanded={mobileFilters} aria-controls="feed-controls"
          onClick={() => setMobileFilters(!mobileFilters)}>Фильтры{filterCount > 0 && ' · ' + filterCount}</button>
        <div className="catalog-controls" id="feed-controls" data-open={mobileFilters}>
          <div className="catalog-field">
            <label id="feed-category-label" htmlFor="feed-category">Категория</label>
            <OrderSelect id="feed-category" options={categories} value={category} onChange={value => update('category', value)} />
          </div>
          <OrderSkills token={token} hint="все выбранные" selected={skills} onChange={value => update('skills', value)} />
          <BudgetField id="budget-from" label="Бюджет от" value={budgetFrom} error={budgetErrors.budgetFrom}
            onChange={value => update('budgetFrom', value)} />
          <BudgetField id="budget-to" label="Бюджет до" value={budgetTo} error={budgetErrors.budgetTo}
            onChange={value => update('budgetTo', value)} />
          {filtered && data?.totalItems !== 0 && <button type="button" className="catalog-reset" onClick={reset}>Сбросить фильтры</button>}
        </div>
      </aside>
      <section className="catalog-results" aria-label="Результаты поиска">
        <div className="feed-search-tools">
          <label className="registration-field">
            <span>Поиск по названию и описанию</span>
            <input type="search" value={q} placeholder="Например, интеграция" onChange={event => update('q', event.target.value)} />
          </label>
          <div className="catalog-field">
            <label id="feed-sort-label" htmlFor="feed-sort">Сортировка</label>
            <OrderSelect id="feed-sort" value={sort} options={sorting} onChange={value => { setSort(value); setPage(0) }} />
          </div>
        </div>
        {refreshError ? <p role="alert">Не удалось обновить сеанс. <button onClick={retryRefresh}>Повторить</button></p>
          : invalid ? <p role="status">Проверьте значения бюджета.</p>
          : token && result?.error ? <p role="alert">Не удалось загрузить задания. <button onClick={() => setAttempt(n => n + 1)}>Повторить</button></p>
          : !data ? <p role="status">Загружаем задания…</p>
          : <>
            <p className="catalog-count" role="status">Найдено: {countFormat.format(data.totalItems)}</p>
            {data.totalItems === 0 && (filtered ? <div className="feed-empty">
              <p>По вашим условиям заданий не найдено</p>
              <button type="button" onClick={reset}>Сбросить фильтры</button>
            </div> : <p>Пока нет опубликованных заданий.</p>)}
            {data.totalItems > 0 && data.items.length === 0 && <p>На этой странице больше нет заданий. <button onClick={() => setPage(0)}>На первую страницу</button></p>}
            {data.items.map(order => <article key={order.id} className="own-order">
              <div className="order-heading"><h2><a className="profile-link" href={'/orders/' + order.id}>{order.title}</a></h2><span>{order.category}</span></div>
              <p className="order-excerpt">{order.description}</p>
              <OrderTerms order={order} />
            </article>)}
            {data.items.length > 0 && data.totalPages > 1 && <nav aria-label="Страницы заданий" className="catalog-pager">
              <button disabled={page === 0} onClick={() => setPage(page - 1)}>Назад</button>
              <span>{page + 1} из {data.totalPages}</span>
              <button disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Вперёд</button>
            </nav>}
          </>}
      </section>
    </div>
  </main>
}
