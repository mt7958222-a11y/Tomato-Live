import { useState } from 'react'
import { api } from './api.js'

export default function SupportAssistant({ token, orders }) {
  const [orderId, setOrderId] = useState('')
  const [question, setQuestion] = useState('')
  const [answer, setAnswer] = useState('')
  const [source, setSource] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function ask(event) {
    event.preventDefault()
    setBusy(true); setError(''); setAnswer(''); setSource('')
    try {
      const result = await api('/support/ask', { token, body: { order_id: Number(orderId), question } })
      setAnswer(result.answer); setSource(result.source)
    } catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }

  return <section className="support-assistant" aria-label="AI customer support">
    <h2>AI Customer Support</h2>
    <p>Ask about one of your orders. Answers use verified order information.</p>
    <form onSubmit={ask}>
      <label>Order
        <select required value={orderId} onChange={e => setOrderId(e.target.value)}>
          <option value="">Select an order</option>
          {orders.map(o => <option key={o.id} value={o.id}>Order {o.id} — {o.status}</option>)}
        </select>
      </label>
      <label>Your question
        <input required maxLength={1000} value={question} onChange={e => setQuestion(e.target.value)} placeholder="Where is my delivery?" />
      </label>
      <button disabled={busy || !orderId || !question.trim()}>{busy ? 'Checking…' : 'Ask support'}</button>
    </form>
    {error && <p role="alert">{error}</p>}
    {answer && <div role="status"><p>{answer}</p><small>Answer source: {source === 'GROQ_AI' ? 'AI with verified order data' : 'Verified order-data fallback'}</small></div>}
  </section>
}
