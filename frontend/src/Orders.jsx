import { useCallback, useEffect, useState } from 'react'
import { api } from './api.js'
import NewOrder from './NewOrder.jsx'
import SupportAssistant from './SupportAssistant.jsx'

const STEPS = ['PLACED', 'ACCEPTED', 'READY', 'PICKED_UP', 'DELIVERED']
const LABEL = {
  ACCEPTED: 'Accept',
  READY: 'Mark ready',
  PICKED_UP: 'Confirm pickup',
  DELIVERED: 'Confirm delivery',
  CANCELLED: 'Cancel order'
}

function actions(role, o) {
  const s = o.status
  if (role === 'CUSTOMER') return ['PLACED', 'ACCEPTED'].includes(s) ? ['CANCELLED'] : []
  const cancel = ['PLACED', 'ACCEPTED', 'READY'].includes(s) ? ['CANCELLED'] : []
  if (role === 'RESTAURANT') {
    return [...(s === 'PLACED' && o.paid ? ['ACCEPTED'] : s === 'ACCEPTED' ? ['READY'] : []), ...cancel]
  }
  if (role === 'RIDER') return s === 'READY' ? ['PICKED_UP'] : s === 'PICKED_UP' ? ['DELIVERED'] : []
  return cancel
}

function LiveTracking({ token, orderId }) {
  const [tracking, setTracking] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()

    async function connect() {
      try {
        const response = await fetch(`/api/orders/${orderId}/tracking/stream`, {
          headers: { Authorization: `Bearer ${token}` },
          signal: controller.signal
        })

        if (!response.ok) throw new Error(`Tracking unavailable (${response.status})`)
        if (!response.body) throw new Error('Live tracking is not supported by this browser')

        const reader = response.body.getReader()
        const decoder = new TextDecoder()
        let buffer = ''

        while (!controller.signal.aborted) {
          const { value, done } = await reader.read()
          if (done) break

          buffer += decoder.decode(value, { stream: true })
          const events = buffer.split(/\r?\n\r?\n/)
          buffer = events.pop() || ''

          for (const event of events) {
            const data = event.split(/\r?\n/)
              .filter(line => line.startsWith('data:'))
              .map(line => line.slice(5).trim())
              .join('\n')

            if (data) {
              try {
                setTracking(JSON.parse(data))
                setError('')
              } catch {
                // Ignore incomplete or invalid event data.
              }
            }
          }
        }
      } catch (e) {
        if (e.name !== 'AbortError') setError(e.message)
      }
    }

    connect()
    return () => controller.abort()
  }, [token, orderId])

  return <div className="tracking-panel" aria-live="polite">
    <h3>Live delivery tracking</h3>
    {error && <p role="alert">{error}</p>}
    {!tracking && !error && <p>Connecting to live tracking...</p>}
    {tracking && <>
      <p>Status: <strong>{String(tracking.status || 'Unknown').replace('_', ' ')}</strong></p>
      {tracking.rider_id && <p>Rider ID: {tracking.rider_id}</p>}
      {tracking.rider_location ? <>
        <p>Rider latitude: {tracking.rider_location.latitude}</p>
        <p>Rider longitude: {tracking.rider_location.longitude}</p>
      </> : <p>{tracking.message || 'Waiting for rider location...'}</p>}
      {tracking.eta_minutes != null && <p>Estimated arrival: <strong>{tracking.eta_minutes} minutes</strong></p>}
    </>}
  </div>
}

export default function Orders({ user: { token, role, id } }) {
  const [orders, setOrders] = useState(null)
  const [error, setError] = useState('')
  const [gpsMessage, setGpsMessage] = useState('')

  const load = useCallback(
    () => api('/orders', { token }).then(setOrders).catch(e => setError(e.message)),
    [token]
  )

  useEffect(() => {
    load()
    const t = setInterval(load, 3000)
    return () => clearInterval(t)
  }, [load])

  // Riders automatically report their current GPS location every 5 seconds.
  useEffect(() => {
    if (role !== 'RIDER' || !id) return

    if (!navigator.geolocation) {
      setGpsMessage('GPS is not supported by this browser.')
      return
    }

    let active = true

    const sendLocation = () => {
      navigator.geolocation.getCurrentPosition(
        async position => {
          if (!active) return
          try {
            await api(`/riders/${id}/location`, {
              token,
              body: {
                latitude: position.coords.latitude,
                longitude: position.coords.longitude
              }
            })
            if (active) setGpsMessage('GPS location updated.')
          } catch (e) {
            if (active) setGpsMessage(`GPS update failed: ${e.message}`)
          }
        },
        err => {
          if (active) setGpsMessage(`GPS unavailable: ${err.message}`)
        },
        { enableHighAccuracy: true, timeout: 10000, maximumAge: 0 }
      )
    }

    sendLocation()
    const timer = setInterval(sendLocation, 5000)

    return () => {
      active = false
      clearInterval(timer)
    }
  }, [role, id, token])

  async function move(orderId, status) {
    setError('')
    try {
      await api(`/orders/${orderId}/status`, { token, body: { status } })
      load()
    } catch (e) {
      setError(e.message)
    }
  }

  return <div className="columns">
    {role === 'CUSTOMER' && <NewOrder token={token} onPlaced={load} />}

    <section>
      <h1>Orders</h1>
      {role === 'CUSTOMER' && orders && <SupportAssistant token={token} orders={orders} />}

      {role === 'RIDER' && gpsMessage && <p aria-live="polite">{gpsMessage}</p>}
      {error && <p role="alert">{error}</p>}

      {orders?.length === 0 && (
        <p>{role === 'CUSTOMER' ? 'No orders yet. Place your first one.' : 'No orders yet.'}</p>
      )}

      {orders?.map(o => <article key={o.id}>
        <h2>Order {o.id}</h2>
        <p>₹{(o.total / 100).toFixed(2)}, {o.paid ? 'paid' : 'awaiting payment'}</p>

        {o.status === 'CANCELLED' ? <p>Cancelled</p> :
          <ol>
            {STEPS.map((s, i) => (
              <li
                key={s}
                className={i <= STEPS.indexOf(o.status) ? 'done' : ''}
                aria-current={s === o.status ? 'step' : undefined}
              >
                {s.replace('_', ' ').toLowerCase()}
              </li>
            ))}
          </ol>
        }

        {actions(role, o).map(a => (
          <button
            key={a}
            className={a === 'CANCELLED' ? 'quiet' : ''}
            onClick={() => move(o.id, a)}
          >
            {LABEL[a]}
          </button>
        ))}

        {role === 'CUSTOMER' && o.rider_id && !['DELIVERED', 'CANCELLED'].includes(o.status) && (
          <LiveTracking token={token} orderId={o.id} />
        )}
      </article>)}
    </section>
  </div>
}
