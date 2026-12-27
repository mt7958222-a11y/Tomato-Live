import { useState } from 'react'
import { api } from './api.js'

export default function Auth({ onLogin }) {
  const [isNew, setNew] = useState(false)
  const [f, setF] = useState({ name: '', email: '', password: '', role: 'CUSTOMER', lat: '', lng: '' })
  const [error, setError] = useState('')
  const field = (key, label, type = 'text') =>
    <label>{label}<input type={type} step="any" required value={f[key]} onChange={e => setF({ ...f, [key]: e.target.value })} /></label>

  async function submit(e) {
    e.preventDefault(); setError('')
    try {
      const body = isNew ? { ...f, lat: f.lat ? +f.lat : null, lng: f.lng ? +f.lng : null } : { email: f.email, password: f.password }
      const { token } = await api(isNew ? '/auth/register' : '/auth/login', { body })
      const claims = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')))
      onLogin({ token, role: claims.role, ...(claims.sub != null ? { id: Number(claims.sub) } : {}) })
    } catch (err) { setError(err.message) }
  }

  return <form onSubmit={submit} className="stack">
    <h1>{isNew ? 'Create your account' : 'Log in'}</h1>
    {isNew && field('name', 'Name')}
    {field('email', 'Email', 'email')}
    {field('password', 'Password (8 characters or more)', 'password')}
    {isNew && <label>I am a<select value={f.role} onChange={e => setF({ ...f, role: e.target.value })}>
      <option value="CUSTOMER">Customer</option><option value="RESTAURANT">Restaurant</option><option value="RIDER">Rider</option>
    </select></label>}
    {isNew && f.role === 'RESTAURANT' && <>{field('lat', 'Latitude', 'number')}{field('lng', 'Longitude', 'number')}</>}
    {error && <p role="alert">{error}</p>}
    <button>{isNew ? 'Create account' : 'Log in'}</button>
    <button type="button" className="quiet" onClick={() => { setNew(!isNew); setError('') }}>
      {isNew ? 'I already have an account' : 'Create an account'}</button>
  </form>
}
