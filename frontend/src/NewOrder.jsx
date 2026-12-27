import { useEffect, useState } from 'react'
import { api } from './api.js'

const newKey = () =>
  `${Date.now()}-${Math.random().toString(36).slice(2)}`

export default function NewOrder({ token, onPlaced }) {
  const [places, setPlaces] = useState([])
  const [form, setForm] = useState({
    place: '',
    name: '',
    quantity: 1,
    price: ''
  })
  const [key, setKey] = useState(newKey)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    api('/restaurants', { token })
      .then(setPlaces)
      .catch(e => setError(e.message))
  }, [token])

  const set = k => e => {
    setForm({ ...form, [k]: e.target.value })
    setKey(newKey())
  }

  function getLocation() {
    return new Promise((resolve, reject) => {
      if (!navigator.geolocation) {
        reject(new Error('Geolocation is not supported by your browser'))
        return
      }

      navigator.geolocation.getCurrentPosition(
        position => resolve({
          delivery_latitude: position.coords.latitude,
          delivery_longitude: position.coords.longitude
        }),
        () => reject(
          new Error('Please allow location access to place your order.')
        ),
        {
          enableHighAccuracy: true,
          timeout: 15000,
          maximumAge: 0
        }
      )
    })
  }

  async function submit(e) {
    e.preventDefault()
    setBusy(true)
    setError('')

    try {
      const location = await getLocation()

      await api('/orders', {
        token,
        headers: { 'Idempotency-Key': key },
        body: {
          restaurant_id: +form.place,
          items: [{
            name: form.name,
            quantity: +form.quantity,
            unit_price: Math.round(form.price * 100)
          }],
          ...location
        }
      })

      setKey(newKey())
      onPlaced()
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="stack">
      <h2>Place an order</h2>

      <label>
        Restaurant
        <select required value={form.place} onChange={set('place')}>
          <option value="">Choose a restaurant</option>
          {places.map(p => (
            <option key={p.id} value={p.id}>{p.name}</option>
          ))}
        </select>
      </label>

      <label>
        Item
        <input required value={form.name} onChange={set('name')} />
      </label>

      <label>
        Quantity
        <input
          type="number"
          min="1"
          max="100"
          required
          value={form.quantity}
          onChange={set('quantity')}
        />
      </label>

      <label>
        Price each (₹)
        <input
          type="number"
          min="0.01"
          max="100000"
          step="0.01"
          required
          value={form.price}
          onChange={set('price')}
        />
      </label>

      {error && <p role="alert">{error}</p>}

      <button disabled={busy}>
        {busy ? 'Getting location and placing order...' : 'Place order'}
      </button>
    </form>
  )
}