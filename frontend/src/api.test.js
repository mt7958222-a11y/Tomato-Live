import { afterEach, describe, expect, it, vi } from 'vitest'
import { api } from './api.js'

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('api()', () => {
  it('sends a GET request by default', async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => ({ success: true })
    })

    vi.stubGlobal('fetch', fetchMock)

    const result = await api('/restaurants')

    expect(fetchMock).toHaveBeenCalledWith('/api/restaurants', {
      method: 'GET',
      headers: { 'Content-Type': 'application/json' },
      body: undefined
    })
    expect(result).toEqual({ success: true })
  })

  it('sends POST body and authorization token', async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 201,
      json: async () => ({ id: 1 })
    })

    vi.stubGlobal('fetch', fetchMock)

    await api('/orders', {
      token: 'test-token',
      body: { restaurantId: 1 }
    })

    expect(fetchMock).toHaveBeenCalledWith('/api/orders', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer test-token'
      },
      body: JSON.stringify({ restaurantId: 1 })
    })
  })

  it('throws the API error message for failed requests', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: false,
      status: 400,
      json: async () => ({
        error: { message: 'Invalid order' }
      })
    }))

    await expect(api('/orders')).rejects.toThrow('Invalid order')
  })

  it('uses a fallback message when the API response has no error message', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: false,
      status: 500,
      json: async () => null
    }))

    await expect(api('/orders')).rejects.toThrow('Request failed (500)')
  })
})
