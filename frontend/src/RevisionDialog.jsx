import { useEffect, useRef, useState } from 'react'

export default function RevisionDialog({ busy, error, onDismiss, onConfirm }) {
  const dialog = useRef(null)
  const field = useRef(null)
  const [invalid, setInvalid] = useState(false)
  useEffect(() => {
    const element = dialog.current
    element.showModal()
    field.current.focus()
    return () => element.close()
  }, [])

  function dismiss() {
    if (!busy) {
      dialog.current.close()
      onDismiss()
    }
  }

  function submit(event) {
    event.preventDefault()
    const comment = field.current.value.trim()
    if (!comment) {
      setInvalid(true)
      field.current.focus()
      return
    }
    setInvalid(false)
    onConfirm(comment)
  }

  return <dialog ref={dialog} className="order-dialog" aria-labelledby="revision-heading" onCancel={event => {
    event.preventDefault()
    dismiss()
  }}>
    <form className="order-fields" onSubmit={submit} noValidate>
      <h2 id="revision-heading">Вернуть результат на доработку</h2>
      <div className="registration-field">
        <label htmlFor="revision-comment">Что нужно исправить</label>
        <textarea id="revision-comment" ref={field} rows="4" maxLength="5000" aria-invalid={invalid ? true : undefined}
          aria-describedby={invalid ? 'revision-error' : undefined} />
        {invalid && <p id="revision-error" className="registration-error" role="alert">Опишите, что нужно исправить.</p>}
      </div>
      {error && <p className="registration-error" role="alert">{error}</p>}
      <div className="order-actions">
        <button type="button" className="order-keep" onClick={dismiss} disabled={busy}>Отмена</button>
        <button type="submit" className="order-confirm" disabled={busy}>{busy ? 'Отправляем…' : 'Вернуть на доработку'}</button>
      </div>
    </form>
  </dialog>
}
