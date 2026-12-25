import { useEffect, useState } from 'react'
import { CustomerForm, ExecutorForm, SkillsForm, availability } from './ProfileForms.jsx'
import { SkillTag } from './SkillTags.jsx'
import Portfolio from './Portfolio.jsx'
import ExecutorReviews from './ExecutorReviews.jsx'
import { ratingText } from './rating.js'
import './profile.css'

export default function ProfilePage({ session, executorId, expired, refreshError, retryRefresh, notice }) {
  const [loaded, setLoaded] = useState(null)
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  const executor = session.user.role === 'EXECUTOR'
  const endpoint = executorId ? '/executors/' + encodeURIComponent(executorId) : executor ? '/executors/me' : '/customers/me'
  const token = expired ? null : session.tokens.accessToken

  useEffect(() => {
    if (!token || loaded) return
    const controller = new AbortController()
    const options = { headers: { Authorization: 'Bearer ' + token }, signal: controller.signal }
    async function read(path) {
      const response = await fetch('/api/v1' + path, options)
      if (!response.ok) throw new Error(response.status === 404 ? 'Профиль не найден.' : 'Не удалось загрузить профиль.')
      return response.json()
    }
    Promise.all([read(endpoint), executor && !executorId ? read('/skills') : []])
      .then(([profile, skills]) => {
        if (!controller.signal.aborted) setLoaded({ profile, skills })
      })
      .catch(reason => {
        if (!controller.signal.aborted) setError(reason.message === 'Профиль не найден.' ? reason.message : 'Не удалось загрузить профиль.')
      })
    return () => controller.abort()
  }, [token, loaded, endpoint, executor, executorId, attempt])

  async function save(path, data) {
    const response = await fetch('/api/v1' + path, {
      method: 'PUT',
      headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: JSON.stringify(data),
    })
    if (!response.ok) throw new Error(String(response.status))
  }

  async function reloadSkills() {
    const response = await fetch('/api/v1/executors/me', { headers: { Authorization: 'Bearer ' + token } })
    if (!response.ok) throw new Error(String(response.status))
    return (await response.json()).skills
  }

  return (
      <main className="profile-main">
        <div className="profile-title">
          <h1>{executorId ? 'Профиль исполнителя' : 'Мой профиль'}</h1>
          <div className="profile-actions">
            {!executorId && executor && <a className="profile-link" href={'/executors/' + session.user.id}>Открыть публичный профиль</a>}
            {executorId === session.user.id && <a className="profile-link" href="/profile">Редактировать профиль</a>}
            {loaded && (executorId || executor) && <ShareLink id={executorId || session.user.id} />}
          </div>
        </div>
        <div className="registration-panel registration-fields">
          {notice && <p className="registration-error" role="alert">{notice}</p>}
          {expired && <div role="status">
            <p>{refreshError ? 'Не удалось обновить сеанс.' : 'Обновляем сеанс…'}</p>
            {refreshError && <button type="button" onClick={retryRefresh}>Повторить</button>}
          </div>}
          {loaded ? (
            executorId ? <PublicProfile profile={loaded.profile} />
              : executor ? <>
                <div className="profile-actions">
                  <a className="profile-link" href="/verification">Верификация</a>
                  <span>{{ VERIFIED: 'Проверен', PENDING: 'На проверке', REJECTED: 'Отклонён' }[loaded.profile.verificationStatus] || 'Не проверен'}</span>
                </div>
                <ExecutorForm profile={loaded.profile} disabled={expired} save={data => save(endpoint, data)} />
                <SkillsForm selected={loaded.profile.skills} catalog={loaded.skills} disabled={expired}
                  save={data => save('/executors/me/skills', data)} reload={reloadSkills} />
              </> : <CustomerForm profile={loaded.profile} disabled={expired} save={data => save(endpoint, data)} />
          ) : error ? <>
            <p className="registration-error" role="alert">{error}</p>
            <button type="button" onClick={() => { setError(''); setAttempt(attempt + 1) }}>Повторить загрузку</button>
          </> : !expired && <p role="status">Загружаем профиль…</p>}
          {loaded && (executorId || executor) && <Portfolio initialItems={loaded.profile.portfolio || []}
            token={token} editable={executor && !executorId} />}
          {loaded && executorId && <ExecutorReviews executorId={executorId} token={token} />}
        </div>
      </main>
  )
}

function ShareLink({ id }) {
  const [status, setStatus] = useState('')
  useEffect(() => {
    if (status !== 'copied') return
    const timer = setTimeout(() => setStatus(''), 2200)
    return () => clearTimeout(timer)
  }, [status])
  const url = new URL('/executors/' + id, window.location.origin).href
  async function copy() {
    try {
      await navigator.clipboard.writeText(url)
      setStatus('copied')
    } catch {
      setStatus('manual')
    }
  }
  return <div className="profile-share">
    <button type="button" className="account-logout copy-link" aria-label="Скопировать ссылку на профиль" onClick={copy}>
      <svg aria-hidden="true" width="18" height="18" viewBox="2 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
        {status === 'copied' ? <path d="m5 12 4 4 10-10" /> : <>
          <rect x="8" y="8" width="12" height="13" rx="2" />
          <path d="M15 8V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h3" />
        </>}
      </svg>
    </button>
    <span className="copy-tooltip" data-visible={status === 'copied'} aria-hidden="true">{status === 'copied' ? 'Ссылка скопирована' : 'Скопировать ссылку на профиль'}</span>
    <span role="status" className="visually-hidden">{status === 'copied' ? 'Ссылка скопирована.' : ''}</span>
    {status === 'manual' && <div className="registration-field">
      <label htmlFor="share-url">Скопируйте ссылку вручную</label>
      <input id="share-url" value={url} readOnly onFocus={event => event.target.select()} />
    </div>}
  </div>
}

const yearForms = { one: 'год', few: 'года', many: 'лет' }
const plural = new Intl.PluralRules('ru-RU')

function PublicProfile({ profile }) {
  const { displayName, headline, bio, skills, hourlyRate, experienceYears, isStudent, university } = profile
  return <article className="registration-fields public-profile">
    <header className="public-identity">
      <h2>{displayName}</h2>
      {profile.verificationStatus === 'VERIFIED' && <p>Проверен</p>}
      {headline && <p className="public-headline">{headline}</p>}
    </header>
    {bio && <p className="profile-bio">{bio}</p>}
    <dl>
      <div><dt>Рейтинг</dt><dd>{ratingText(profile)}</dd></div>
      {experienceYears != null && <div><dt>Опыт работы</dt><dd>{experienceYears} {yearForms[plural.select(experienceYears)]}</dd></div>}
      {hourlyRate != null && <div><dt>Ставка в час</dt><dd>{Number(hourlyRate).toLocaleString('ru-RU')} ₽</dd></div>}
      {profile.availability && <div><dt>Доступность</dt><dd>{availability[profile.availability]}</dd></div>}
      {isStudent && <div><dt>Образование</dt><dd>{university ? 'Студент · ' + university : 'Студент'}</dd></div>}
    </dl>
    <section><h3>Навыки</h3>
      {skills?.length ? <ul className="skill-tags">{skills.map(({ skill, level }) =>
        <li key={skill.id}><SkillTag name={skill.name} level={level} /></li>)}</ul> : <p>Навыки пока не указаны.</p>}
    </section>
  </article>
}
