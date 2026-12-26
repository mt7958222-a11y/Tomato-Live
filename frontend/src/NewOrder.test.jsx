import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import NewOrder from './NewOrder.jsx'
import { api } from './api.js'

vi.mock('./api.js', () => ({
  api: vi.fn()
}))

describe('NewOrder component', () => {
  let onPlaced

  beforeEach(() => {
    vi.clearAllMocks()
    onPlaced = vi.fn()
    api.mockResolvedValue([])
  })

  it('loads and displays restaurants', async () => {
    api.mockResolvedValue([{ id: 1, name: 'Test Restaurant' }])

    render(<NewOrder token="test-token" onPlaced={onPlaced} />)

    expect(await screen.findByRole('option', {
      name: 'Test Restaurant'
    })).toBeInTheDocument()

    expect(api).toHaveBeenCalledWith('/restaurants', {
      token: 'test-token'
    })
  })

  it('places an order successfully', async () => {
    api.mockResolvedValueOnce([{ id: 1, name: 'Test Restaurant' }])
    api.mockResolvedValueOnce({ id: 101 })

    render(<NewOrder token="test-token" onPlaced={onPlaced} />)

    await screen.findByRole('option', { name: 'Test Restaurant' })

    fireEvent.change(screen.getByLabelText('Restaurant'), {
      target: { value: '1' }
    })

    fireEvent.change(screen.getByLabelText('Item'), {
      target: { value: 'Pizza' }
    })

    fireEvent.change(screen.getByLabelText('Quantity'), {
      target: { value: '2' }
    })

    fireEvent.change(screen.getByLabelText(/Price each/), {
      target: { value: '150.50' }
    })

    fireEvent.click(screen.getByRole('button', { name: 'Place order' }))

    await waitFor(() => {
      expect(api).toHaveBeenLastCalledWith('/orders', {
        token: 'test-token',
        headers: {
          'Idempotency-Key': expect.any(String)
        },
        body: {
          restaurant_id: 1,
          items: [{
            name: 'Pizza',
            quantity: 2,
            unit_price: 15050
          }]
        }
      })

      expect(onPlaced).toHaveBeenCalledTimes(1)
    })
  })

  it('displays restaurant loading errors', async () => {
    api.mockRejectedValueOnce(new Error('Unable to load restaurants'))

    render(<NewOrder token="test-token" onPlaced={onPlaced} />)

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Unable to load restaurants'
    )
  })

  it('displays order placement errors', async () => {
    api.mockResolvedValueOnce([{ id: 1, name: 'Test Restaurant' }])
    api.mockRejectedValueOnce(new Error('Order failed'))

    render(<NewOrder token="test-token" onPlaced={onPlaced} />)

    await screen.findByRole('option', { name: 'Test Restaurant' })

    fireEvent.change(screen.getByLabelText('Restaurant'), {
      target: { value: '1' }
    })

    fireEvent.change(screen.getByLabelText('Item'), {
      target: { value: 'Burger' }
    })

    fireEvent.change(screen.getByLabelText(/Price each/), {
      target: { value: '100' }
    })

    fireEvent.click(screen.getByRole('button', { name: 'Place order' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Order failed')
    expect(onPlaced).not.toHaveBeenCalled()
  })
})
