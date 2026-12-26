import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react'
import Orders from './Orders.jsx'
import { api } from './api.js'

vi.mock('./api.js', () => ({
  api: vi.fn()
}))

vi.mock('./NewOrder.jsx', () => ({
  default: () => <div>New Order Form</div>
}))

describe('Orders component', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('loads and displays customer orders', async () => {
    api.mockResolvedValue([
      { id: 1, total: 25000, paid: true, status: 'PLACED' }
    ])

    render(<Orders user={{ token: 'token', role: 'CUSTOMER' }} />)

    expect(screen.getByText('New Order Form')).toBeInTheDocument()
    expect(await screen.findByText('Order 1')).toBeInTheDocument()
    expect(screen.getByText('₹250.00, paid')).toBeInTheDocument()
    expect(api).toHaveBeenCalledWith('/orders', { token: 'token' })
  })

  it('shows an empty orders message', async () => {
    api.mockResolvedValue([])

    render(<Orders user={{ token: 'token', role: 'CUSTOMER' }} />)

    expect(await screen.findByText('No orders yet. Place your first one.')).toBeInTheDocument()
  })

  it('shows the restaurant empty orders message', async () => {
    api.mockResolvedValue([])

    render(<Orders user={{ token: 'token', role: 'RESTAURANT' }} />)

    expect(await screen.findByText('No orders yet.')).toBeInTheDocument()
    expect(screen.queryByText('New Order Form')).not.toBeInTheDocument()
  })

  it('allows a customer to cancel an eligible order', async () => {
    api.mockResolvedValueOnce([
      { id: 2, total: 10000, paid: true, status: 'PLACED' }
    ])
    api.mockResolvedValueOnce({})
    api.mockResolvedValueOnce([
      { id: 2, total: 10000, paid: true, status: 'CANCELLED' }
    ])

    render(<Orders user={{ token: 'token', role: 'CUSTOMER' }} />)
    await screen.findByText('Order 2')

    fireEvent.click(screen.getByRole('button', { name: 'Cancel order' }))

    await waitFor(() => {
      expect(api).toHaveBeenCalledWith('/orders/2/status', {
        token: 'token',
        body: { status: 'CANCELLED' }
      })
    })
  })

  it('allows a restaurant to accept a paid order', async () => {
    api.mockResolvedValueOnce([
      { id: 3, total: 15000, paid: true, status: 'PLACED' }
    ])
    api.mockResolvedValueOnce({})
    api.mockResolvedValueOnce([
      { id: 3, total: 15000, paid: true, status: 'ACCEPTED' }
    ])

    render(<Orders user={{ token: 'token', role: 'RESTAURANT' }} />)
    await screen.findByText('Order 3')

    fireEvent.click(screen.getByRole('button', { name: 'Accept' }))

    await waitFor(() => {
      expect(api).toHaveBeenCalledWith('/orders/3/status', {
        token: 'token',
        body: { status: 'ACCEPTED' }
      })
    })
  })

  it('allows a restaurant to mark an accepted order ready', async () => {
    api.mockResolvedValueOnce([
      { id: 4, total: 20000, paid: true, status: 'ACCEPTED' }
    ])
    api.mockResolvedValueOnce({})
    api.mockResolvedValueOnce([
      { id: 4, total: 20000, paid: true, status: 'READY' }
    ])

    render(<Orders user={{ token: 'token', role: 'RESTAURANT' }} />)
    await screen.findByText('Order 4')

    fireEvent.click(screen.getByRole('button', { name: 'Mark ready' }))

    await waitFor(() => {
      expect(api).toHaveBeenCalledWith('/orders/4/status', {
        token: 'token',
        body: { status: 'READY' }
      })
    })
  })

  it('allows a rider to confirm pickup', async () => {
    api.mockResolvedValueOnce([
      { id: 5, total: 30000, paid: true, status: 'READY' }
    ])
    api.mockResolvedValueOnce({})
    api.mockResolvedValueOnce([
      { id: 5, total: 30000, paid: true, status: 'PICKED_UP' }
    ])

    render(<Orders user={{ token: 'token', role: 'RIDER' }} />)
    await screen.findByText('Order 5')

    fireEvent.click(screen.getByRole('button', { name: 'Confirm pickup' }))

    await waitFor(() => {
      expect(api).toHaveBeenCalledWith('/orders/5/status', {
        token: 'token',
        body: { status: 'PICKED_UP' }
      })
    })
  })

  it('allows a rider to confirm delivery', async () => {
    api.mockResolvedValueOnce([
      { id: 6, total: 30000, paid: true, status: 'PICKED_UP' }
    ])
    api.mockResolvedValueOnce({})
    api.mockResolvedValueOnce([
      { id: 6, total: 30000, paid: true, status: 'DELIVERED' }
    ])

    render(<Orders user={{ token: 'token', role: 'RIDER' }} />)
    await screen.findByText('Order 6')

    fireEvent.click(screen.getByRole('button', { name: 'Confirm delivery' }))

    await waitFor(() => {
      expect(api).toHaveBeenCalledWith('/orders/6/status', {
        token: 'token',
        body: { status: 'DELIVERED' }
      })
    })
  })

  it('displays order loading errors', async () => {
    api.mockRejectedValue(new Error('Unable to load orders'))

    render(<Orders user={{ token: 'token', role: 'RIDER' }} />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Unable to load orders')
  })

  it('displays status update errors', async () => {
    api.mockResolvedValueOnce([
      { id: 7, total: 10000, paid: true, status: 'READY' }
    ])
    api.mockRejectedValueOnce(new Error('Update failed'))

    render(<Orders user={{ token: 'token', role: 'RIDER' }} />)
    await screen.findByText('Order 7')

    fireEvent.click(screen.getByRole('button', { name: 'Confirm pickup' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Update failed')
  })

  it('displays cancelled orders without progress steps', async () => {
    api.mockResolvedValue([
      { id: 8, total: 10000, paid: false, status: 'CANCELLED' }
    ])

    render(<Orders user={{ token: 'token', role: 'CUSTOMER' }} />)

    expect(await screen.findByText('Cancelled')).toBeInTheDocument()
    expect(screen.queryByRole('list')).not.toBeInTheDocument()
  })

  it('does not allow a restaurant to accept an unpaid order', async () => {
    api.mockResolvedValue([
      { id: 9, total: 10000, paid: false, status: 'PLACED' }
    ])

    render(<Orders user={{ token: 'token', role: 'RESTAURANT' }} />)
    await screen.findByText('Order 9')

    expect(screen.queryByRole('button', { name: 'Accept' })).not.toBeInTheDocument()
  })

  it('polls orders every three seconds', async () => {
    vi.useFakeTimers()
    api.mockResolvedValue([])

    render(<Orders user={{ token: 'token', role: 'RIDER' }} />)

    await act(async () => {
      await Promise.resolve()
    })

    expect(api).toHaveBeenCalledTimes(1)

    await act(async () => {
      vi.advanceTimersByTime(3000)
      await Promise.resolve()
    })

    expect(api).toHaveBeenCalledTimes(2)
  })
it('allows an admin to cancel an eligible order', async () => {
  api.mockResolvedValue([
    { id: 10, total: 15000, paid: true, status: 'PLACED' }
  ])

  render(<Orders user={{ token: 'token', role: 'ADMIN' }} />)

  await screen.findByText('Order 10')

  expect(
    screen.getByRole('button', { name: 'Cancel order' })
  ).toBeInTheDocument()
})
})