import { render, screen, fireEvent } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-dom/client', () => ({
  createRoot: vi.fn(() => ({
    render: vi.fn()
  }))
}))

vi.mock('./Auth.jsx', () => ({
  default: ({ onLogin }) => (
    <div>
      <p>Mock Auth</p>
      <button
        onClick={() =>
          onLogin({
            id: 1,
            email: 'test@example.com',
            role: 'CUSTOMER'
          })
        }
      >
        Mock Login
      </button>
    </div>
  )
}))

vi.mock('./Orders.jsx', () => ({
  default: ({ user }) => (
    <div>
      <p>Mock Orders</p>
      <p>Logged in as {user.email}</p>
    </div>
  )
}))

vi.mock('./TestingDashboard.jsx', () => ({
  default: ({ onBack }) => (
    <div>
      <p>Mock Testing Dashboard</p>
      <button onClick={onBack}>Back to App</button>
    </div>
  )
}))

import { App } from './main.jsx'

describe('App', () => {
  beforeEach(() => {
    sessionStorage.clear()
  })

  it('shows authentication when no user is logged in', () => {
    render(<App />)

    expect(screen.getByText('Mock Auth')).toBeInTheDocument()
    expect(screen.queryByText('Mock Orders')).not.toBeInTheDocument()
  })

  it('switches to the testing dashboard', () => {
    render(<App />)

    fireEvent.click(
      screen.getByRole('button', { name: 'Testing Dashboard' })
    )

    expect(screen.getByText('Mock Testing Dashboard')).toBeInTheDocument()
  })

  it('returns to the application from the dashboard', () => {
    render(<App />)

    fireEvent.click(
      screen.getByRole('button', { name: 'Testing Dashboard' })
    )

    fireEvent.click(
      screen.getByRole('button', { name: 'Back to App' })
    )

    expect(screen.getByText('Mock Auth')).toBeInTheDocument()
  })

  it('logs in and saves the user in session storage', () => {
    render(<App />)

    fireEvent.click(screen.getByRole('button', { name: 'Mock Login' }))

    expect(screen.getByText('Mock Orders')).toBeInTheDocument()
    expect(
      screen.getByText('Logged in as test@example.com')
    ).toBeInTheDocument()

    expect(JSON.parse(sessionStorage.getItem('user'))).toEqual({
      id: 1,
      email: 'test@example.com',
      role: 'CUSTOMER'
    })
  })

  it('logs out and clears the saved user', () => {
    sessionStorage.setItem(
      'user',
      JSON.stringify({
        id: 1,
        email: 'test@example.com',
        role: 'CUSTOMER'
      })
    )

    render(<App />)

    expect(screen.getByText('Mock Orders')).toBeInTheDocument()

    fireEvent.click(
      screen.getByRole('button', { name: /Log out/i })
    )

    expect(screen.getByText('Mock Auth')).toBeInTheDocument()
    expect(sessionStorage.getItem('user')).toBeNull()
  })

  it('loads an existing user from session storage', () => {
    sessionStorage.setItem(
      'user',
      JSON.stringify({
        id: 2,
        email: 'existing@example.com',
        role: 'ADMIN'
      })
    )

    render(<App />)

    expect(
      screen.getByText('Logged in as existing@example.com')
    ).toBeInTheDocument()
  })
})