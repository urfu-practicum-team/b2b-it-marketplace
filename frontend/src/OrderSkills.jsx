import { useState } from 'react'
import useOrderResource from './useOrderResource.js'

export default function OrderSkills({ token, selected, onChange, error, hint = 'необязательно' }) {
  const [open, setOpen] = useState(false)
  const [attempt, setAttempt] = useState(0)
  const [filter, setFilter] = useState('')
  const result = useOrderResource(open ? '/skills' : null, token, attempt)
  const options = result?.data?.filter(skill => skill.name.toLocaleLowerCase().includes(filter.trim().toLocaleLowerCase()))
  return <div className="order-skills">
    <strong>Навыки <small>{hint}</small></strong>
    <details className="catalog-picker" open={open} onToggle={event => setOpen(event.currentTarget.open)}>
      <summary>Выбрать навыки</summary>
      <div className="catalog-picker-body">
        {result?.error ? <div role="alert">Не удалось загрузить навыки. <button type="button" className="account-logout" onClick={() => setAttempt(n => n + 1)}>Повторить</button></div>
          : !result ? <p>Загружаем навыки…</p>
          : result.data.length === 0 ? <p>Справочник навыков пуст.</p> : <>
            <input type="search" aria-label="Поиск навыка" placeholder="Найти навык" value={filter} onChange={event => setFilter(event.target.value)} />
            <div className="catalog-options">
              {options.map(skill => <label key={skill.id}>
                <input type="checkbox" checked={selected.some(item => item.id === skill.id)}
                  onChange={event => onChange(event.target.checked ? [...selected, skill] : selected.filter(item => item.id !== skill.id))} />
                {skill.name}
              </label>)}
              {!options.length && <p>Навыки не найдены.</p>}
            </div>
          </>}
      </div>
    </details>
    {selected.length > 0 && <ul className="catalog-tags" aria-label="Выбранные навыки">
      {selected.map(skill => <li key={skill.id}>{skill.name}</li>)}
    </ul>}
    {error && <span className="registration-error">{error}</span>}
  </div>
}
