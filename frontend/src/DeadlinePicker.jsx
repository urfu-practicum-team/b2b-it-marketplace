import { useEffect, useRef, useState } from 'react'

const monthLabel = new Intl.DateTimeFormat('ru-RU', { month: 'long', year: 'numeric' })
const fullDate = new Intl.DateTimeFormat('ru-RU', { day: 'numeric', month: 'long', year: 'numeric' })
const shortDate = new Intl.DateTimeFormat('ru-RU', { day: '2-digit', month: '2-digit', year: 'numeric' })
const weekdays = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс']

function localDate(iso) {
  const [year, month, day] = iso.split('-').map(Number)
  return new Date(year, month - 1, day, 12)
}

function isoDate(date) {
  return [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-')
}

function shiftDays(date, count) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate() + count, 12)
}

function shiftMonths(date, count) {
  const lastDay = new Date(date.getFullYear(), date.getMonth() + count + 1, 0)
  return new Date(lastDay.getFullYear(), lastDay.getMonth(), Math.min(date.getDate(), lastDay.getDate()), 12)
}

function mondayIndex(date) {
  return (date.getDay() + 6) % 7
}

export function earliestDeadline() {
  return isoDate(shiftDays(new Date(), 1))
}

export default function DeadlinePicker({ id, value, onSelect, error }) {
  const [cursor, setCursor] = useState(null)
  const root = useRef(null)
  const trigger = useRef(null)
  const activeDay = useRef(null)
  const focusDay = useRef(false)
  const minimum = earliestDeadline()
  const open = cursor !== null

  useEffect(() => {
    if (open && focusDay.current) {
      activeDay.current?.focus()
      focusDay.current = false
    }
  }, [open, cursor])

  useEffect(() => {
    if (!open) {
      return
    }
    function dismiss(event) {
      if (!root.current?.contains(event.target)) {
        setCursor(null)
      }
    }
    document.addEventListener('pointerdown', dismiss)
    document.addEventListener('focusin', dismiss)
    return () => {
      document.removeEventListener('pointerdown', dismiss)
      document.removeEventListener('focusin', dismiss)
    }
  }, [open])

  function showDay(date, moveFocus = true) {
    focusDay.current = moveFocus
    setCursor(isoDate(date) < minimum ? localDate(minimum) : date)
  }

  function close() {
    setCursor(null)
    trigger.current?.focus()
  }

  function navigate(event) {
    if (event.key === 'Escape') {
      event.preventDefault()
      close()
      return
    }
    if (event.target !== activeDay.current) {
      return
    }
    const moves = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7, Home: -mondayIndex(cursor), End: 6 - mondayIndex(cursor) }
    if (Object.hasOwn(moves, event.key)) {
      event.preventDefault()
      showDay(shiftDays(cursor, moves[event.key]))
    } else if (event.key === 'PageUp' || event.key === 'PageDown') {
      event.preventDefault()
      showDay(shiftMonths(cursor, (event.key === 'PageUp' ? -1 : 1) * (event.shiftKey ? 12 : 1)))
    }
  }

  const weeks = []
  if (open) {
    const first = new Date(cursor.getFullYear(), cursor.getMonth(), 1, 12)
    const days = new Date(cursor.getFullYear(), cursor.getMonth() + 1, 0).getDate()
    const offset = mondayIndex(first)
    for (let week = 0; week * 7 < days + offset; week++) {
      weeks.push(weekdays.map((_, column) => {
        const day = week * 7 + column - offset + 1
        return day < 1 || day > days ? null : shiftDays(first, day - 1)
      }))
    }
  }

  return <div ref={root} className="deadline-picker">
    <button id={id} name={id} ref={trigger} type="button" className="deadline-trigger"
      aria-labelledby={id + '-label ' + id + '-value'} aria-invalid={Boolean(error)}
      aria-describedby={error ? id + '-error' : undefined}
      aria-haspopup="dialog" aria-expanded={open} aria-controls={open ? id + '-calendar' : undefined}
      onClick={() => {
        if (open) {
          close()
        } else {
          showDay(localDate(value || minimum))
        }
      }}>
      <span id={id + '-value'}>{value ? shortDate.format(localDate(value)) : 'Выберите дату'}</span>
      <span className="deadline-icon" aria-hidden="true" />
    </button>
    {open && <div role="dialog" aria-label="Выбор срока выполнения" className="deadline-calendar" id={id + '-calendar'} onKeyDown={navigate}>
      <div className="deadline-toolbar">
        <button type="button" aria-label="Предыдущий месяц" disabled={isoDate(cursor).slice(0, 7) === minimum.slice(0, 7)}
          onClick={() => showDay(shiftMonths(cursor, -1))}>‹</button>
        <strong id={id + '-month'} aria-live="polite">{monthLabel.format(cursor)}</strong>
        <button type="button" aria-label="Следующий месяц" onClick={() => showDay(shiftMonths(cursor, 1))}>›</button>
      </div>
      <table role="grid" aria-labelledby={id + '-month'}>
        <thead><tr>{weekdays.map(day => <th scope="col" key={day}>{day}</th>)}</tr></thead>
        <tbody>{weeks.map((week, row) => <tr key={row}>{week.map((date, column) => {
          if (!date) {
            return <td key={column} />
          }
          const iso = isoDate(date)
          const focused = iso === isoDate(cursor)
          return <td key={column} aria-selected={value === iso}>
            <button type="button" ref={focused ? activeDay : null} tabIndex={focused ? 0 : -1}
              disabled={iso < minimum} aria-label={fullDate.format(date)}
              onClick={() => {
                if (iso >= earliestDeadline()) {
                  onSelect(iso)
                  close()
                } else {
                  showDay(localDate(earliestDeadline()))
                }
              }}>{date.getDate()}</button>
          </td>
        })}</tr>)}</tbody>
      </table>
    </div>}
  </div>
}
