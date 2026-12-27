import { useEffect, useRef, useState } from 'react'

export default function AccountHeader({ user, logout, loggingOut, path }) {
  const [open, setOpen] = useState(false)
  const menu = useRef(null)
  const trigger = useRef(null)
  useEffect(() => {
    if (!open) return
    function dismiss(event) {
      if (!menu.current?.contains(event.target)) setOpen(false)
    }
    function escape(event) {
      if (event.key === 'Escape') {
        setOpen(false)
        trigger.current?.focus()
      }
    }
    document.addEventListener('pointerdown', dismiss)
    document.addEventListener('focusin', dismiss)
    document.addEventListener('keydown', escape)
    return () => {
      document.removeEventListener('pointerdown', dismiss)
      document.removeEventListener('focusin', dismiss)
      document.removeEventListener('keydown', escape)
    }
  }, [open])
  return <header className="registration-header account-header">
    <a href="/">IT Подряд</a>
    <div className="account-menu" ref={menu}>
      <button className="account-trigger" type="button" ref={trigger} aria-label={'Меню аккаунта: ' + user.fullName}
        aria-expanded={open} aria-controls={open ? 'account-navigation' : undefined} onClick={() => setOpen(!open)}>
        <span>{user.fullName}</span>
      </button>
      {open && <nav id="account-navigation" aria-label="Аккаунт" className="account-navigation">
        {user.role === 'EXECUTOR' && <a href="/orders" aria-current={/^\/orders\/?$/.test(path) ? 'page' : undefined}>Поиск заданий</a>}
        {user.role === 'EXECUTOR' && <a href="/proposals/my" aria-current={/^\/proposals\/my\/?$/.test(path) ? 'page' : undefined}>Мои отклики</a>}
        {user.role === 'CUSTOMER' && <a href="/orders/my" aria-current={/^\/orders\/my\/?$/.test(path) ? 'page' : undefined}>Мои задания</a>}
        {user.role === 'CUSTOMER' && <a href="/orders/new" aria-current={/^\/orders\/new\/?$/.test(path) ? 'page' : undefined}>Новое задание</a>}
        {user.role === 'CUSTOMER' && <a href="/executors" aria-current={/^\/executors\/?$/.test(path) ? 'page' : undefined}>Поиск исполнителей</a>}
        {['CUSTOMER', 'EXECUTOR'].includes(user.role) && <a href="/deals" aria-current={/^\/deals(\/|$)/.test(path) ? 'page' : undefined}>Сделки</a>}
        {user.role === 'ADMIN' && <a href="/admin/commission" aria-current={/^\/admin\/commission\/?$/.test(path) ? 'page' : undefined}>Комиссия платформы</a>}
        {user.role === 'ADMIN' && <a href="/admin/disputes" aria-current={/^\/admin\/disputes\/?$/.test(path) ? 'page' : undefined}>Споры</a>}
        {user.role === 'ADMIN' && <a href="/admin/verification-requests" aria-current={/^\/admin\/verification-requests(\/|$)/.test(path) ? 'page' : undefined}>Верификация исполнителей</a>}
        {user.role === 'EXECUTOR' && <a href="/verification" aria-current={/^\/verification\/?$/.test(path) ? 'page' : undefined}>Верификация</a>}
        {['CUSTOMER', 'EXECUTOR'].includes(user.role) && <a href="/profile" aria-current={/^\/profile\/?$/.test(path) ? 'page' : undefined}>Мой профиль</a>}
        <button type="button" onClick={logout} disabled={loggingOut}>{loggingOut ? 'Выходим…' : 'Выйти'}</button>
      </nav>}
    </div>
  </header>
}
