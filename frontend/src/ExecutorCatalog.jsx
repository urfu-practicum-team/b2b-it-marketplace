import { useEffect, useState } from 'react'
import { levels } from './SkillTags.jsx'
import { ratingText } from './rating.js'
import './catalog.css'

function useCatalogRequest(path, token, attempt) {
  const [result, setResult] = useState(null)
  useEffect(() => {
    if (!token) {
      return
    }
    const controller = new AbortController()
    async function load() {
      try {
        const response = await fetch('/api/v1' + path, {
          headers: { Authorization: 'Bearer ' + token }, signal: controller.signal,
        })
        if (!response.ok) {
          throw new Error(String(response.status))
        }
        const data = await response.json()
        if (!controller.signal.aborted) {
          setResult({ path, token, attempt, data })
        }
      } catch {
        if (!controller.signal.aborted) {
          setResult({ path, token, attempt, error: true })
        }
      }
    }
    load()
    return () => controller.abort()
  }, [path, token, attempt])
  return result?.path === path && result.token === token && result.attempt === attempt ? result : null
}

const numberFormat = new Intl.NumberFormat('ru-RU')
const yearForms = { one: 'год', few: 'года', many: 'лет' }
const plural = new Intl.PluralRules('ru-RU')

function SkillFilter({ skills, selected, onChange }) {
  const [search, setSearch] = useState('')
  const options = skills.filter(skill => skill.name.toLocaleLowerCase().includes(search.trim().toLocaleLowerCase()))
  return <div className="catalog-field">
    <strong>Навыки</strong>
    <details className="catalog-picker">
      <summary>Выбрать навыки</summary>
      <div className="catalog-picker-body">
        {skills.length > 8 && <input type="search" aria-label="Поиск навыка" placeholder="Найти навык"
          value={search} onChange={event => setSearch(event.target.value)} />}
        <div className="catalog-options">
          {options.map(skill => <label key={skill.id}>
            <input type="checkbox" checked={selected.some(item => item.id === skill.id)}
              onChange={event => onChange(event.target.checked
                ? [...selected, { id: skill.id, name: skill.name, level: '' }]
                : selected.filter(item => item.id !== skill.id))} />
            {skill.name}
          </label>)}
          {!options.length && <p>Навыки не найдены</p>}
        </div>
      </div>
    </details>
    {selected.map(skill => <fieldset className="catalog-level" key={skill.id}>
      <legend>{skill.name} · уровень от</legend>
      <div className="catalog-segments">
        {Object.entries({ '': 'Любой', ...levels }).map(([value, name]) => <label key={value}>
          <input type="radio" name={'level-' + skill.id} value={value} checked={value === skill.level}
            onChange={() => onChange(selected.map(item => item.id === skill.id ? { ...item, level: value } : item))} />
          <span>{name}</span>
        </label>)}
      </div>
    </fieldset>)}
  </div>
}

function ExecutorRow({ executor }) {
  const { displayName, userId, experienceYears, hourlyRate, headline, topSkills } = executor
  const initials = displayName.trim().split(/\s+/).slice(0, 2).map(word => Array.from(word)[0]).join('')
  return <article className="catalog-entry">
    <span className="catalog-initials" aria-hidden="true">{initials}</span>
    <div className="catalog-person">
      <h2><a href={'/executors/' + userId}>{displayName}</a></h2>
      <p className="catalog-experience">{executor.verificationStatus === 'VERIFIED' && 'Проверен · '}Рейтинг · {ratingText(executor)}</p>
      {headline && <p>{headline}</p>}
      {experienceYears != null && <p className="catalog-experience">Опыт · {experienceYears} {yearForms[plural.select(experienceYears)]}</p>}
      {topSkills.length > 0 && <ul className="catalog-tags" aria-label="Навыки">
        {topSkills.map(skill => <li key={skill.id}>{skill.name}</li>)}
      </ul>}
    </div>
    {hourlyRate != null && <span className="catalog-rate" aria-label={'Ставка ' + hourlyRate + ' рублей в час'}>
      {numberFormat.format(hourlyRate)} ₽<small> / час</small>
    </span>}
  </article>
}

export default function ExecutorCatalog({ token, notice, refreshError, retryRefresh }) {
  const [selected, setSelected] = useState([])
  const [experience, setExperience] = useState('')
  const [rate, setRate] = useState('')
  const [rating, setRating] = useState('')
  const [verifiedOnly, setVerifiedOnly] = useState(false)
  const [mobileFilters, setMobileFilters] = useState(false)
  const [page, setPage] = useState(0)
  const [attempt, setAttempt] = useState(0)
  const invalidExperience = experience !== '' && !/^\d+$/.test(experience) || Number(experience) > 60
  const invalidRate = rate !== '' && !/^\d{1,8}([.,]\d{0,2})?$/.test(rate)
  const invalidRating = rating !== '' && !/^([0-4]([.,]\d?)?|5([.,]0?)?)$/.test(rating)
  const invalid = invalidExperience || invalidRate || invalidRating
  const query = new URLSearchParams({ page })
  if (selected.length) {
    query.set('skillIds', selected.map(skill => skill.id).join(','))
    const thresholds = selected.filter(skill => skill.level).map(skill => skill.id + ':' + skill.level)
    if (thresholds.length) {
      query.set('skillLevels', thresholds.join(','))
    }
  }
  if (experience) {
    query.set('minExperienceYears', String(Number(experience)))
  }
  if (rate) {
    query.set('maxHourlyRate', String(Number(rate.replace(',', '.'))))
  }
  if (rating) {
    query.set('minRating', String(Number(rating.replace(',', '.'))))
  }
  if (verifiedOnly) {
    query.set('verifiedOnly', 'true')
  }
  const skills = useCatalogRequest('/skills', token, attempt)
  const results = useCatalogRequest('/executors?' + query, invalid ? null : token, attempt)
  const activeCount = selected.length + Number(!!experience) + Number(!!rate) + Number(!!rating) + Number(verifiedOnly)

  function update(setter, value) {
    setter(value)
    setPage(0)
  }

  function reset() {
    setSelected([])
    setExperience('')
    setRate('')
    setRating('')
    setVerifiedOnly(false)
    setPage(0)
  }

  return <main className="catalog-main">
    <h1>Поиск исполнителей</h1>
    {notice && <p className="registration-error" role="alert">{notice}</p>}
    <div className="catalog-columns">
      <aside className="catalog-filter" aria-label="Фильтры поиска">
        <h2 className="catalog-filter-title">Фильтры</h2>
        <button type="button" className="catalog-mobile-toggle" aria-expanded={mobileFilters}
          aria-controls="catalog-controls" onClick={() => setMobileFilters(!mobileFilters)}>
          Фильтры{activeCount > 0 && ' · ' + activeCount}
        </button>
        <div className="catalog-controls" id="catalog-controls" data-open={mobileFilters}>
          <SkillFilter skills={skills?.data ?? []} selected={selected} onChange={value => update(setSelected, value)} />
          <label className="catalog-field">
            <strong>Опыт работы, от</strong>
            <span className="catalog-number">
              <input inputMode="numeric" placeholder="Любой" value={experience} aria-invalid={invalidExperience}
                aria-describedby={invalidExperience ? 'experience-error' : undefined}
                onChange={event => update(setExperience, event.target.value)} />
              <span aria-hidden="true">лет</span>
            </span>
          </label>
          {invalidExperience && <p className="registration-error" id="experience-error">Введите целое число от 0 до 60.</p>}
          <label className="catalog-field">
            <strong>Ставка в час, до</strong>
            <span className="catalog-number">
              <input inputMode="decimal" placeholder="Любая" value={rate} aria-invalid={invalidRate}
                aria-describedby={invalidRate ? 'rate-error' : undefined} onChange={event => update(setRate, event.target.value)} />
              <span aria-hidden="true">₽</span>
            </span>
          </label>
          {invalidRate && <p className="registration-error" id="rate-error">Введите сумму от 0 до 99 999 999,99 ₽.</p>}
          <label className="catalog-field">
            <strong>Рейтинг, от</strong>
            <span className="catalog-number">
              <input inputMode="decimal" placeholder="Любой" value={rating} aria-invalid={invalidRating}
                aria-describedby={invalidRating ? 'rating-error' : undefined} onChange={event => update(setRating, event.target.value)} />
              <span aria-hidden="true">из 5</span>
            </span>
          </label>
          {invalidRating && <p className="registration-error" id="rating-error">Введите число от 0 до 5, не больше одного знака после запятой.</p>}
          <label className="catalog-check">
            <input type="checkbox" checked={verifiedOnly} onChange={event => update(setVerifiedOnly, event.target.checked)} />
            Только проверенные
          </label>
          {activeCount > 0 && <button type="button" className="catalog-reset" onClick={reset}>Сбросить фильтры</button>}
        </div>
      </aside>
      <section className="catalog-results" aria-label="Результаты поиска">
        {!token ? <div role="status">{refreshError ? 'Не удалось обновить сеанс.' : 'Обновляем сеанс…'}
          {refreshError && <button type="button" onClick={retryRefresh}>Повторить</button>}</div>
          : (skills?.error || results?.error) ? <div role="alert">
            <p>Не удалось загрузить результаты поиска.</p>
            <button type="button" onClick={() => setAttempt(attempt + 1)}>Повторить загрузку</button>
          </div> : invalid ? <p role="status">Проверьте значения фильтров.</p>
          : !results ? <p role="status">Загружаем исполнителей…</p>
          : <>
            <p className="catalog-count" role="status">Найдено: {numberFormat.format(results.data.totalItems)}</p>
            {results.data.items.length === 0 && <p>{activeCount
              ? 'По выбранным условиям исполнителей нет.' : 'Пока нет исполнителей.'}</p>}
            {results.data.items.map(executor => <ExecutorRow key={executor.userId} executor={executor} />)}
            {results.data.totalPages > 1 && <nav aria-label="Страницы результатов" className="catalog-pager">
              <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>Назад</button>
              <span>{page + 1} из {results.data.totalPages}</span>
              <button type="button" disabled={page + 1 >= results.data.totalPages} onClick={() => setPage(page + 1)}>Далее</button>
            </nav>}
          </>}
      </section>
    </div>
  </main>
}
