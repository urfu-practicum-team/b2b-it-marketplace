import { useEffect, useRef } from 'react'

export default function ConfirmDialog({ id, heading, children, keepLabel, confirmLabel, busy, error, onDismiss, onConfirm }) {
  const dialog = useRef(null)
  const keep = useRef(null)
  useEffect(() => {
    const element = dialog.current
    element.showModal()
    keep.current.focus()
    return () => element.close()
  }, [])

  function dismiss() {
    if (!busy) {
      dialog.current.close()
      onDismiss()
    }
  }

  return <dialog ref={dialog} className="order-dialog" role="alertdialog" aria-labelledby={id + '-heading'}
    aria-describedby={id + '-description'} onCancel={event => {
      event.preventDefault()
      dismiss()
    }}>
    <h2 id={id + '-heading'}>{heading}</h2>
    <p id={id + '-description'}>{children}</p>
    {error && <p className="registration-error" role="alert">{error}</p>}
    <div className="order-actions">
      <button ref={keep} type="button" className="order-keep" onClick={dismiss} disabled={busy}>{keepLabel}</button>
      <button type="button" className="order-confirm" onClick={onConfirm} disabled={busy}>{busy ? 'Отправляем…' : confirmLabel}</button>
    </div>
  </dialog>
}
