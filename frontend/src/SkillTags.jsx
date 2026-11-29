import { useRef, useState } from 'react'

const steps = { ArrowLeft: -1, ArrowUp: -1, ArrowRight: 1, ArrowDown: 1 }

export const levels = { JUNIOR: 'Junior', MIDDLE: 'Middle', SENIOR: 'Senior' }

export function SkillTag({ name, level, onClick, disabled, expanded }) {
  const className = 'skill-tag skill-' + level.toLowerCase()
  const text = name + ' · ' + levels[level]
  return onClick ? <button type="button" className={className} onClick={onClick} disabled={disabled} aria-expanded={expanded}>{text}</button>
    : <span className={className}>{text}</span>
}

export function EditableSkills({ rows, skillName, busy, editingId, editorOpen, move, edit }) {
  const list = useRef(null)
  const pointer = useRef(null)
  const suppressClick = useRef(false)
  const [target, setTarget] = useState(null)
  const [controls, setControls] = useState(null)
  const activeIndex = rows.findIndex(row => row.skillId === controls)
  const sortable = rows.length > 1
  const disabled = busy || editorOpen

  function dropIndex(event) {
    const item = document.elementFromPoint(event.clientX, event.clientY)?.closest('[data-skill-index]')
    return item?.parentElement === list.current ? Number(item.dataset.skillIndex) : -1
  }

  function start(event, from) {
    if (disabled || pointer.current || event.button !== 0 || !event.isPrimary) return
    suppressClick.current = false
    pointer.current = { id: event.pointerId, from, x: event.clientX, y: event.clientY, dragging: false }
    event.currentTarget.setPointerCapture(event.pointerId)
  }

  function track(event) {
    const drag = pointer.current
    if (!drag || drag.id !== event.pointerId) return
    if (!drag.dragging && Math.hypot(event.clientX - drag.x, event.clientY - drag.y) < 5) return
    drag.dragging = true
    suppressClick.current = true
    setControls(null)
    setTarget({ from: drag.from, to: dropIndex(event), x: event.clientX, y: event.clientY })
  }

  function cancel() {
    pointer.current = null
    setTarget(null)
  }

  function finish(event) {
    const drag = pointer.current
    if (!drag || drag.id !== event.pointerId) return
    cancel()
    if (drag.dragging && !disabled) {
      const to = dropIndex(event)
      if (to !== -1 && to !== drag.from) move(drag.from, to)
    }
  }

  function step(from, offset) {
    const to = from + offset
    if (disabled || to < 0 || to >= rows.length) return
    setControls(null)
    const handle = list.current.children[from].querySelector('.skill-handle')
    handle.focus()
    move(from, to).then(() => {
      if (handle.isConnected && document.activeElement === document.body) handle.focus()
    })
  }

  return <>
    {sortable && <p className="registration-hint" id="skill-order-hint">Перетащите навык за ручку или выберите её и используйте стрелки.</p>}
    <ul className="skill-tags editable-skills" ref={list}>
      {rows.map((row, index) => {
        const name = skillName(row.skillId)
        const insert = target?.to === index && target.from !== index
          ? target.from < index ? 'after' : 'before' : undefined
        return <li key={row.skillId} data-skill-index={index} data-insert={insert}
          className={'editable-skill skill-' + row.level.toLowerCase()}>
          {sortable && <button type="button" className="skill-handle" aria-label={'Переместить навык ' + name}
            aria-describedby="skill-order-hint" aria-expanded={activeIndex === index && !disabled} aria-disabled={disabled}
            onPointerDown={event => start(event, index)} onPointerMove={track} onPointerUp={finish}
            onPointerCancel={event => { if (pointer.current?.id === event.pointerId) cancel() }}
            onLostPointerCapture={event => { if (pointer.current?.id === event.pointerId) cancel() }}
            onKeyDown={event => {
              if (event.key === 'Escape') { cancel(); setControls(null) }
              if (Object.hasOwn(steps, event.key)) {
                event.preventDefault()
                if (!event.repeat) step(index, steps[event.key])
              }
            }}
            onClick={event => {
              if (!disabled && !(suppressClick.current && event.detail > 0)) {
                setControls(activeIndex === index ? null : row.skillId)
              }
              suppressClick.current = false
            }}>
            <svg aria-hidden="true" width="12" height="16" viewBox="0 0 12 16" fill="currentColor">
              <path d="M2 2h2v2H2z M8 2h2v2H8z M2 7h2v2H2z M8 7h2v2H8z M2 12h2v2H2z M8 12h2v2H8z" />
            </svg>
          </button>}
          <SkillTag name={name} level={row.level} disabled={busy} expanded={editingId === row.skillId}
            onClick={() => { setControls(null); edit(row) }} />
        </li>
      })}
    </ul>
    {target && rows[target.from] && !disabled && <div className="skill-drag-preview" aria-hidden="true" style={{ left: target.x, top: target.y }}>
      <SkillTag name={skillName(rows[target.from].skillId)} level={rows[target.from].level} />
    </div>}
    {sortable && !disabled && activeIndex !== -1 && <div className="profile-actions" role="group" aria-label={'Позиция навыка ' + skillName(controls)}>
      <span>{skillName(controls)} · {activeIndex + 1} из {rows.length}</span>
      <button className="account-logout" type="button" disabled={activeIndex === 0} onClick={() => step(activeIndex, -1)}>Раньше</button>
      <button className="account-logout" type="button" disabled={activeIndex === rows.length - 1} onClick={() => step(activeIndex, 1)}>Позже</button>
    </div>}
  </>
}
