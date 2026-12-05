import { useEffect, useRef, useState } from 'react'

export default function OrderSelect({ id, value, options, onChange, placeholder, disabled, required, error }) {
  const [active, setActive] = useState(null)
  const root = useRef(null)
  const search = useRef({ text: '', time: 0 })
  const selected = options.findIndex(option => option.value === value)
  const open = active !== null

  useEffect(() => {
    if (!open) {
      return
    }
    function dismiss(event) {
      if (!root.current?.contains(event.target)) {
        setActive(null)
      }
    }
    document.addEventListener('pointerdown', dismiss)
    return () => document.removeEventListener('pointerdown', dismiss)
  }, [open])

  useEffect(() => {
    if (active !== null) {
      document.getElementById(id + '-option-' + active)?.scrollIntoView?.({ block: 'nearest' })
    }
  }, [active, id])

  function choose(index) {
    onChange(options[index].value)
    setActive(null)
    search.current.text = ''
  }

  function keyDown(event) {
    const key = event.key
    if (key === 'Escape' || key === 'Tab') {
      if (open && key === 'Escape') {
        event.preventDefault()
      }
      setActive(null)
      return
    }
    if (key === 'Enter' || key === ' ') {
      event.preventDefault()
      if (open) {
        choose(active)
      } else {
        setActive(Math.max(selected, 0))
      }
      return
    }
    if (['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(key)) {
      event.preventDefault()
      if (key === 'Home') {
        setActive(0)
      } else if (key === 'End') {
        setActive(options.length - 1)
      } else if (!open) {
        setActive(selected < 0 && key === 'ArrowUp' ? options.length - 1 : Math.max(0, selected))
      } else {
        setActive(Math.min(options.length - 1, Math.max(0, active + (key === 'ArrowDown' ? 1 : -1))))
      }
      return
    }
    if (key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
      const now = Date.now()
      const letter = key.toLocaleLowerCase('ru')
      const prefix = now - search.current.time < 600 ? search.current.text + letter : letter
      search.current = { text: prefix, time: now }
      const index = options.findIndex(option => option.label.toLocaleLowerCase('ru').startsWith(prefix))
      if (index >= 0) {
        event.preventDefault()
        setActive(index)
      }
    }
  }

  return <div className="order-select" ref={root}>
    <button id={id} name={id} type="button" className="order-select-trigger" role="combobox" disabled={disabled}
      aria-haspopup="listbox" aria-controls={id + '-options'} aria-expanded={open} aria-required={required}
      aria-labelledby={id + '-label'} aria-invalid={Boolean(error)} aria-describedby={error ? id + '-error' : undefined}
      aria-activedescendant={open ? id + '-option-' + active : undefined}
      onClick={() => setActive(open ? null : Math.max(0, selected))} onKeyDown={keyDown} onBlur={() => setActive(null)}>
      <span>{options[selected]?.label ?? placeholder}</span><span className="order-select-arrow" aria-hidden="true" />
    </button>
    <ul className="order-select-menu" id={id + '-options'} role="listbox" aria-labelledby={id + '-label'} hidden={!open}>
      {options.map((option, index) => <li key={option.value} id={id + '-option-' + index} role="option"
        aria-selected={index === selected} data-active={index === active}
        onMouseDown={event => event.preventDefault()} onClick={() => choose(index)}>
        {option.label}
      </li>)}
    </ul>
  </div>
}
