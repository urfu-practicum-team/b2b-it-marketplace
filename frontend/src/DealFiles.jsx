import { useId } from 'react'

export default function DealFiles({ label, files, setFiles, busy, setError }) {
  const id = useId()
  return <div className="deal-files">
    <strong id={id}>{label}</strong>
    <div className="portfolio-attachment">
      <label className="file-picker">
        <input className="visually-hidden" type="file" multiple disabled={busy}
          aria-labelledby={id} aria-describedby={id + '-hint'} onChange={event => {
            const picked = [...event.target.files]
            event.target.value = ''
            if (picked.length) {
              setFiles(current => [...current, ...picked])
              setError('')
            }
          }} />
        {files.length ? 'Добавить файлы' : 'Прикрепить файлы'}
      </label>
      <span id={id + '-hint'} className="registration-hint">До 20 файлов, каждый не больше 10 МБ</span>
    </div>
    {files.map((file, index) => <div className="portfolio-attachment" key={index + file.name}>
      <span>{file.name}</span>
      <button type="button" className="attachment-remove" aria-label={'Убрать ' + file.name} disabled={busy}
        onClick={() => setFiles(current => current.filter((_, position) => position !== index))}>Убрать</button>
    </div>)}
  </div>
}
