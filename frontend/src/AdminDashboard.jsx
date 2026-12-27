import { useCallback, useEffect, useState } from 'react'
import { api } from './api.js'

const money = value => `₹${(Number(value || 0) / 100).toFixed(2)}`

export default function AdminDashboard({ user }) {
  const [data, setData] = useState(null)
  const [riders, setRiders] = useState([])
  const [error, setError] = useState('')
  const load = useCallback(async () => {
    try {
      const [dashboard, performance] = await Promise.all([
        api('/admin/dashboard', { token: user.token }),
        api('/admin/rider-performance', { token: user.token })
      ])
      setData(dashboard); setRiders(performance); setError('')
    } catch (e) { setError(e.message) }
  }, [user.token])
  useEffect(() => { load(); const timer = setInterval(load, 10000); return () => clearInterval(timer) }, [load])
  const s = data?.summary
  return <main className="admin-dashboard">
    <div className="dashboard-heading"><div><span className="dashboard-eyebrow">OPERATIONS OVERVIEW</span><h1>Admin Dashboard</h1><p>Live order, revenue and rider performance metrics.</p></div><span className="coverage-updated">Auto-refresh: 10 seconds</span></div>
    {error && <p role="alert">{error}</p>}
    {s && <div className="dashboard-summary">
      <article><small>Total orders</small><strong>{s.total_orders}</strong></article>
      <article><small>Completed</small><strong>{s.completed_orders}</strong></article>
      <article><small>Open orders</small><strong>{s.open_orders}</strong></article>
      <article><small>Delivered revenue</small><strong>{money(s.revenue_paise)}</strong></article>
      <article><small>Riders</small><strong>{s.total_riders}</strong></article>
      <article><small>Customers</small><strong>{s.total_customers}</strong></article>
      <article><small>Restaurants</small><strong>{s.total_restaurants}</strong></article>
    </div>}
    <h2>Rider performance</h2>
    <div className="coverage-table-wrap"><table className="coverage-table"><thead><tr><th>Rider</th><th>Completed deliveries</th><th>Avg. delivery time</th><th>Active load</th><th>Capacity</th></tr></thead><tbody>
      {riders.map(r => <tr key={r.rider_id}><td>{r.rider_name} (#{r.rider_id})</td><td>{r.completed_deliveries}</td><td>{r.average_delivery_minutes == null ? '—' : `${r.average_delivery_minutes} min`}</td><td>{r.active_load}</td><td>{r.capacity}</td></tr>)}
      {!riders.length && <tr><td colSpan="5">No rider data available.</td></tr>}
    </tbody></table></div>
    <h2>Recent orders</h2>
    <div className="coverage-table-wrap"><table className="coverage-table"><thead><tr><th>Order</th><th>Status</th><th>Amount</th><th>Payment</th><th>Rider</th></tr></thead><tbody>
      {(data?.recent_orders || []).map(o => <tr key={o.id}><td>#{o.id}</td><td>{o.status}</td><td>{money(o.total)}</td><td>{o.paid ? 'Paid' : 'Pending'}</td><td>{o.rider_id ?? 'Unassigned'}</td></tr>)}
    </tbody></table></div>
    <p className="coverage-updated">Dashboard refreshes automatically every 10 seconds.</p>
  </main>
}
