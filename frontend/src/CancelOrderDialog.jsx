import { useEffect, useRef } from 'react'

export default function CancelOrderDialog({ order, onDismiss, onConfirm }) {
  const dialog = useRef(null)
  const keep = useRef(null)
  useEffect(() => {
    const element = dialog.current
    element.showModal()
    keep.current.focus()
    return () => element.close()
  }, [])

  function dismiss() {
    dialog.current.close()
    onDismiss()
  }

  return <dialog ref={dialog} className="order-dialog" role="alertdialog" aria-labelledby="cancel-order-heading"
    aria-describedby="cancel-order-description" onCancel={event => {
      event.preventDefault()
      dismiss()
    }}>
    <h2 id="cancel-order-heading">Снять задание с публикации?</h2>
    <p id="cancel-order-description">«{order.title}» останется в ваших заданиях со статусом «Отменено». После снятия изменить его будет нельзя.</p>
    <div className="order-actions">
      <button ref={keep} type="button" className="order-keep" onClick={dismiss}>Оставить опубликованным</button>
      <button type="button" className="order-confirm" onClick={onConfirm}>Снять с публикации</button>
    </div>
  </dialog>
}
