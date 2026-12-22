import { useCallback, useEffect, useState } from 'react'
import { api } from './api.js'
import NewOrder from './NewOrder.jsx'

const STEPS = ['PLACED', 'ACCEPTED', 'READY', 'PICKED_UP', 'DELIVERED']
const LABEL = { ACCEPTED: 'Accept', READY: 'Mark ready', PICKED_UP: 'Confirm pickup', DELIVERED: 'Confirm delivery', CANCELLED: 'Cancel order' }

function actions(role, o) {
  const s = o.status
  if (role === 'CUSTOMER') return ['PLACED', 'ACCEPTED'].includes(s) ? ['CANCELLED'] : []
  const cancel = ['PLACED', 'ACCEPTED', 'READY'].includes(s) ? ['CANCELLED'] : []
  if (role === 'RESTAURANT') return [...(s === 'PLACED' && o.paid ? ['ACCEPTED'] : s === 'ACCEPTED' ? ['READY'] : []), ...cancel]
  if (role === 'RIDER') return s === 'READY' ? ['PICKED_UP'] : s === 'PICKED_UP' ? ['DELIVERED'] : []
  return cancel
}

export default function Orders({ user: { token, role } }) {
  const [orders, setOrders] = useState(null)
  const [error, setError] = useState('')
  const load = useCallback(() => api('/orders', { token }).then(setOrders).catch(e => setError(e.message)), [token])
  useEffect(() => { load(); const t = setInterval(load, 3000); return () => clearInterval(t) }, [load])

  async function move(id, status) {
    setError('')
    try { await api(`/orders/${id}/status`, { token, body: { status } }); load() }
    catch (e) { setError(e.message) }
  }

  return <div className="columns">
    {role === 'CUSTOMER' && <NewOrder token={token} onPlaced={load} />}
    <section>
      <h1>Orders</h1>
      {error && <p role="alert">{error}</p>}
      {orders?.length === 0 && <p>{role === 'CUSTOMER' ? 'No orders yet. Place your first one.' : 'No orders yet.'}</p>}
      {orders?.map(o => <article key={o.id}>
        <h2>Order {o.id}</h2>
        <p>₹{(o.total / 100).toFixed(2)}, {o.paid ? 'paid' : 'awaiting payment'}</p>
        {o.status === 'CANCELLED' ? <p>Cancelled</p> :
          <ol>{STEPS.map((s, i) => <li key={s} className={i <= STEPS.indexOf(o.status) ? 'done' : ''}
            aria-current={s === o.status ? 'step' : undefined}>{s.replace('_', ' ').toLowerCase()}</li>)}</ol>}
        {actions(role, o).map(a => <button key={a} className={a === 'CANCELLED' ? 'quiet' : ''} onClick={() => move(o.id, a)}>{LABEL[a]}</button>)}
      </article>)}
    </section>
  </div>
}
