import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import Auth from './Auth.jsx'
import { api } from './api.js'

vi.mock('./api.js', () => ({
  api: vi.fn()
}))

const makeToken = (role) => {
  const payload = btoa(JSON.stringify({ role }))
  return `header.${payload}.signature`
}

describe('Auth component', () => {
  let onLogin

  beforeEach(() => {
    vi.clearAllMocks()
    onLogin = vi.fn()
  })

  it('renders the login form', () => {
    render(<Auth onLogin={onLogin} />)

    expect(screen.getByRole('heading', { name: 'Log in' })).toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toBeInTheDocument()
    expect(screen.getByLabelText('Password (8 characters or more)')).toBeInTheDocument()
  })

  it('logs in successfully', async () => {
    api.mockResolvedValue({ token: makeToken('CUSTOMER') })

    render(<Auth onLogin={onLogin} />)

    fireEvent.change(screen.getByLabelText('Email'), {
      target: { value: 'customer@test.com' }
    })

    fireEvent.change(screen.getByLabelText('Password (8 characters or more)'), {
      target: { value: 'password123' }
    })

    fireEvent.click(screen.getByRole('button', { name: 'Log in' }))

    await waitFor(() => {
      expect(api).toHaveBeenCalledWith('/auth/login', {
        body: {
          email: 'customer@test.com',
          password: 'password123'
        }
      })

      expect(onLogin).toHaveBeenCalledWith({
        token: makeToken('CUSTOMER'),
        role: 'CUSTOMER'
      })
    })
  })

  it('displays login errors', async () => {
    api.mockRejectedValue(new Error('Invalid credentials'))

    render(<Auth onLogin={onLogin} />)

    fireEvent.change(screen.getByLabelText('Email'), {
      target: { value: 'wrong@test.com' }
    })

    fireEvent.change(screen.getByLabelText('Password (8 characters or more)'), {
      target: { value: 'wrongpass' }
    })

    fireEvent.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid credentials')
    expect(onLogin).not.toHaveBeenCalled()
  })

  it('switches to registration form', () => {
    render(<Auth onLogin={onLogin} />)

    fireEvent.click(screen.getByRole('button', { name: 'Create an account' }))

    expect(screen.getByRole('heading', { name: 'Create your account' })).toBeInTheDocument()
    expect(screen.getByLabelText('Name')).toBeInTheDocument()
    expect(screen.getByLabelText('I am a')).toBeInTheDocument()
  })

  it('shows restaurant location fields when restaurant role is selected', () => {
    render(<Auth onLogin={onLogin} />)

    fireEvent.click(screen.getByRole('button', { name: 'Create an account' }))

    fireEvent.change(screen.getByLabelText('I am a'), {
      target: { value: 'RESTAURANT' }
    })

    expect(screen.getByLabelText('Latitude')).toBeInTheDocument()
    expect(screen.getByLabelText('Longitude')).toBeInTheDocument()
  })

  it('registers a new customer successfully', async () => {
    api.mockResolvedValue({ token: makeToken('CUSTOMER') })

    render(<Auth onLogin={onLogin} />)

    fireEvent.click(screen.getByRole('button', { name: 'Create an account' }))

    fireEvent.change(screen.getByLabelText('Name'), {
      target: { value: 'Test Customer' }
    })

    fireEvent.change(screen.getByLabelText('Email'), {
      target: { value: 'new@test.com' }
    })

    fireEvent.change(screen.getByLabelText('Password (8 characters or more)'), {
      target: { value: 'password123' }
    })

    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))

    await waitFor(() => {
      expect(api).toHaveBeenCalledWith('/auth/register', {
        body: expect.objectContaining({
          name: 'Test Customer',
          email: 'new@test.com',
          password: 'password123',
          role: 'CUSTOMER',
          lat: null,
          lng: null
        })
      })

      expect(onLogin).toHaveBeenCalled()
    })
  })
it('registers a restaurant with numeric coordinates', async () => {
  api.mockResolvedValue({ token: makeToken('RESTAURANT') })

  render(<Auth onLogin={onLogin} />)

  fireEvent.click(screen.getByRole('button', { name: 'Create an account' }))

  fireEvent.change(screen.getByLabelText('Name'), {
    target: { value: 'Test Restaurant' }
  })

  fireEvent.change(screen.getByLabelText('Email'), {
    target: { value: 'restaurant@test.com' }
  })

  fireEvent.change(screen.getByLabelText('Password (8 characters or more)'), {
    target: { value: 'password123' }
  })

  fireEvent.change(screen.getByLabelText('I am a'), {
    target: { value: 'RESTAURANT' }
  })

  fireEvent.change(screen.getByLabelText('Latitude'), {
    target: { value: '26.847' }
  })

  fireEvent.change(screen.getByLabelText('Longitude'), {
    target: { value: '80.9465' }
  })

  fireEvent.click(screen.getByRole('button', { name: 'Create account' }))

  await waitFor(() => {
    expect(api).toHaveBeenCalledWith('/auth/register', {
      body: expect.objectContaining({
        role: 'RESTAURANT',
        lat: 26.847,
        lng: 80.9465
      })
    })

    expect(onLogin).toHaveBeenCalledWith({
      token: makeToken('RESTAURANT'),
      role: 'RESTAURANT'
    })
  })
})
})
