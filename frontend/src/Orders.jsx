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

  if (role === 'CUSTOMER') {
    return ['PLACED', 'ACCEPTED'].includes(s) ? ['CANCELLED'] : []
  }

  const cancel = ['PLACED', 'ACCEPTED', 'READY'].includes(s)
    ? ['CANCELLED']
    : []

  if (role === 'RESTAURANT') {
    return [
      ...(s === 'PLACED' && o.paid
        ? ['ACCEPTED']
        : s === 'ACCEPTED'
          ? ['READY']
          : []),
      ...cancel
    ]
  }

  if (role === 'RIDER') {
    return s === 'READY'
      ? ['PICKED_UP']
      : s === 'PICKED_UP'
        ? ['DELIVERED']
        : []
  }

  return cancel
}

function LiveTracking({ token, orderId }) {
  const [tracking, setTracking] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()

    async function connect() {
      try {
        const response = await fetch(
          `/api/orders/${orderId}/tracking/stream`,
          {
            headers: { Authorization: `Bearer ${token}` },
            signal: controller.signal
          }
        )

        if (!response.ok) {
          throw new Error(`Tracking unavailable (${response.status})`)
        }

        if (!response.body) {
          throw new Error('Live tracking is not supported by this browser')
        }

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
            const data = event
              .split(/\r?\n/)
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
        if (e.name !== 'AbortError') {
          setError(e.message)
        }
      }
    }

    connect()

    return () => controller.abort()
  }, [token, orderId])

  return (
    <div className="tracking-panel" aria-live="polite">
      <h3>Live delivery tracking</h3>

      {error && <p role="alert">{error}</p>}

      {!tracking && !error && (
        <p>Connecting to live tracking...</p>
      )}

      {tracking && (
        <>
          <p>
            Status:{' '}
            <strong>
              {String(tracking.status || 'Unknown').replace('_', ' ')}
            </strong>
          </p>

          {tracking.rider_id && (
            <p>Rider ID: {tracking.rider_id}</p>
          )}

          {tracking.rider_location ? (
            <>
              <p>
                Rider latitude: {tracking.rider_location.latitude}
              </p>
              <p>
                Rider longitude: {tracking.rider_location.longitude}
              </p>
            </>
          ) : (
            <p>
              {tracking.message || 'Waiting for rider location...'}
            </p>
          )}

          {tracking.eta_minutes != null && (
            <p>
              Estimated arrival:{' '}
              <strong>{tracking.eta_minutes} minutes</strong>
            </p>
          )}
        </>
      )}
    </div>
  )
}

async function loadRazorpayScript() {
  if (window.Razorpay) return true

  return new Promise(resolve => {
    const script = document.createElement('script')
    script.src = 'https://checkout.razorpay.com/v1/checkout.js'
    script.onload = () => resolve(true)
    script.onerror = () => resolve(false)
    document.body.appendChild(script)
  })
}
export default function Orders({ user: { token, role, id } }) {
  const [orders, setOrders] = useState(null)
  const [error, setError] = useState('')
  const [gpsMessage, setGpsMessage] = useState('')
  const [payingOrder, setPayingOrder] = useState(null)
  const [paymentMessage, setPaymentMessage] = useState('')

  const [notifications, setNotifications] = useState({
    items: [],
    unread_count: 0
  })

  // Load notifications every five seconds.
  useEffect(() => {
    let active = true

    const refresh = async () => {
      try {
        const response = await fetch('/api/notifications', {
          headers: {
            Authorization: `Bearer ${token}`
          }
        })

        if (!response.ok) return

        const value = await response.json()

        if (active) {
          setNotifications({
            items: Array.isArray(value?.items) ? value.items : [],
            unread_count: Number(value?.unread_count || 0)
          })
        }
      } catch {
        // Notifications are optional.
      }
    }

    refresh()

    const timer = setInterval(refresh, 5000)

    return () => {
      active = false
      clearInterval(timer)
    }
  }, [token])

  // Mark one notification as read.
  async function markNotificationRead(notificationId) {
    try {
      const response = await fetch(
        `/api/notifications/${notificationId}/read`,
        {
          method: 'POST',
          headers: {
            Authorization: `Bearer ${token}`
          }
        }
      )

      if (!response.ok) {
        throw new Error('Could not mark notification as read')
      }

      setNotifications(current => ({
        ...current,
        unread_count: Math.max(0, current.unread_count - 1),
        items: current.items.map(item =>
          item.id === notificationId
            ? { ...item, read_at: new Date().toISOString() }
            : item
        )
      }))
    } catch (e) {
      setError(e.message)
    }
  }

  // Mark all notifications as read.
  async function markAllNotificationsRead() {
    try {
      const response = await fetch('/api/notifications/read-all', {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${token}`
        }
      })

      if (!response.ok) {
        throw new Error('Could not mark all notifications as read')
      }

      setNotifications(current => ({
        ...current,
        unread_count: 0,
        items: current.items.map(item => ({
          ...item,
          read_at: item.read_at || new Date().toISOString()
        }))
      }))
    } catch (e) {
      setError(e.message)
    }
  }

  // Load orders.
  const load = useCallback(
    () => api('/orders', { token })
      .then(value => setOrders(Array.isArray(value) ? value : []))
      .catch(e => setError(e.message)),
    [token]
  )

  useEffect(() => {
    load()

    const timer = setInterval(load, 3000)

    return () => clearInterval(timer)
  }, [load])

  // Riders automatically report GPS location every five seconds.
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

            if (active) {
              setGpsMessage('GPS location updated.')
            }
          } catch (e) {
            if (active) {
              setGpsMessage(`GPS update failed: ${e.message}`)
            }
          }
        },
        err => {
          if (active) {
            setGpsMessage(`GPS unavailable: ${err.message}`)
          }
        },
        {
          enableHighAccuracy: true,
          timeout: 10000,
          maximumAge: 0
        }
      )
    }

    sendLocation()

    const timer = setInterval(sendLocation, 5000)

    return () => {
      active = false
      clearInterval(timer)
    }
  }, [role, id, token])

  // Start Razorpay checkout for an unpaid customer order.
  async function payOrder(orderId) {
    if (payingOrder !== null) return

    setPayingOrder(orderId)
    setError('')
    setPaymentMessage('')

    try {
      const loaded = await loadRazorpayScript()

      if (!loaded) {
        throw new Error('Could not load Razorpay Checkout. Check your internet connection.')
      }

      const paymentOrder = await api(`/payments/orders/${orderId}/create`, {
        token,
        body: {}
      })

      const checkout = new window.Razorpay({
        key: paymentOrder.key_id,
        amount: paymentOrder.amount,
        currency: paymentOrder.currency,
        name: 'Tomato Live',
        description: `Payment for order #${orderId}`,
        order_id: paymentOrder.razorpay_order_id,

        handler: async response => {
          try {
            await api('/payments/verify', {
              token,
              body: {
                order_id: orderId,
                razorpay_order_id: response.razorpay_order_id,
                razorpay_payment_id: response.razorpay_payment_id,
                razorpay_signature: response.razorpay_signature
              }
            })

            setPaymentMessage(`Payment successful for order #${orderId}.`)
            await load()
          } catch (e) {
            setError(`Payment verification failed: ${e.message}`)
          } finally {
            setPayingOrder(null)
          }
        },

        modal: {
          ondismiss: () => {
            setPaymentMessage('Payment window closed. You can try again.')
            setPayingOrder(null)
          }
        },

        theme: {
          color: '#e65335'
        }
      })

      checkout.on('payment.failed', response => {
        setError(
          response.error?.description || 'Payment failed. Please try again.'
        )
        setPayingOrder(null)
      })

      checkout.open()
    } catch (e) {
      setError(e.message)
      setPayingOrder(null)
    }
  }
  // Update order status.
  async function move(orderId, status) {
    setError('')

    try {
      await api(`/orders/${orderId}/status`, {
        token,
        body: { status }
      })

      load()
    } catch (e) {
      setError(e.message)
    }
  }

  return (
    <div className="columns">
      {role === 'CUSTOMER' && (
        <NewOrder token={token} onPlaced={load} />
      )}

      <section>
        <h1>Orders</h1>

        {/* Notifications */}
        <section
          className="notifications-panel"
          aria-label="Notifications"
        >
          <h2>
            Notifications{' '}
            {notifications.unread_count > 0 && (
              <span>({notifications.unread_count} unread)</span>
            )}
          </h2>

          {notifications.unread_count > 0 && (
            <button
              className="quiet"
              onClick={markAllNotificationsRead}
            >
              Mark All as Read
            </button>
          )}

          {notifications.items.length === 0 ? (
            <p>No notifications yet.</p>
          ) : (
            notifications.items.slice(0, 5).map(item => (
              <div
                className={`notification-item ${
                  item.read_at ? 'read' : 'unread'
                }`}
                key={item.id}
              >
                <span>{item.message}</span>

                {!item.read_at && (
                  <button
                    className="quiet"
                    onClick={() => markNotificationRead(item.id)}
                  >
                    Mark read
                  </button>
                )}
              </div>
            ))
          )}
        </section>

        {role === 'CUSTOMER' && orders && (
          <SupportAssistant token={token} orders={orders} />
        )}

        {role === 'RIDER' && gpsMessage && (
          <p aria-live="polite">{gpsMessage}</p>
        )}

        {error && <p role="alert">{error}</p>}
        {paymentMessage && <p role="status">{paymentMessage}</p>}

        {orders?.length === 0 && (
          <p>
            {role === 'CUSTOMER'
              ? 'No orders yet. Place your first one.'
              : 'No orders yet.'}
          </p>
        )}

        {orders?.map(o => (
          <article key={o.id}>
            <h2>Order {o.id}</h2>

            <p>
              {'\u20B9'}
              {(o.total / 100).toFixed(2)},{' '}
              {o.paid ? 'paid' : 'awaiting payment'}
            </p>

            {o.status === 'CANCELLED' ? (
              <p>Cancelled</p>
            ) : (
              <ol>
                {STEPS.map((s, i) => (
                  <li
                    key={s}
                    className={
                      i <= STEPS.indexOf(o.status) ? 'done' : ''
                    }
                    aria-current={s === o.status ? 'step' : undefined}
                  >
                    {s.replace('_', ' ').toLowerCase()}
                  </li>
                ))}
              </ol>
            )}

            {role === 'CUSTOMER' &&
              !o.paid &&
              o.status === 'PLACED' && (
                <button
                  disabled={payingOrder !== null}
                  onClick={() => payOrder(o.id)}
                >
                  {payingOrder === o.id ? 'Opening payment...' : 'Pay Now'}
                </button>
              )}

            {actions(role, o).map(a => (
              <button
                key={a}
                className={a === 'CANCELLED' ? 'quiet' : ''}
                onClick={() => move(o.id, a)}
              >
                {LABEL[a]}
              </button>
            ))}

            {role === 'CUSTOMER' &&
              o.rider_id &&
              !['DELIVERED', 'CANCELLED'].includes(o.status) && (
                <LiveTracking
                  token={token}
                  orderId={o.id}
                />
              )}
          </article>
        ))}
      </section>
    </div>
  )
}
