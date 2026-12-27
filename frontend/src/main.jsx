import { useState } from 'react'
import { createRoot } from 'react-dom/client'
import Auth from './Auth.jsx'
import Orders from './Orders.jsx'
import TestingDashboard from './TestingDashboard.jsx'
import AdminDashboard from './AdminDashboard.jsx'
import './styles.css'

export function App() {
  const [user, setUser] = useState(() =>
    JSON.parse(sessionStorage.getItem('user') || 'null')
  )

  const [showDashboard, setShowDashboard] = useState(false)
  const [showAdminDashboard, setShowAdminDashboard] = useState(false)

  const save = (u) => {
    if (u) {
      sessionStorage.setItem('user', JSON.stringify(u))
    } else {
      sessionStorage.removeItem('user')
      setShowDashboard(false)
      setShowAdminDashboard(false)
    }
    setUser(u)
  }

  return (
    <>
      <header>
        <strong>Tomato Live</strong>

        <nav className="app-navigation">
          <button
            className="quiet"
            onClick={() => {
              setShowDashboard(!showDashboard)
              setShowAdminDashboard(false)
            }}
          >
            {showDashboard ? 'Tomato Live' : 'Testing Dashboard'}
          </button>

          {user?.role === 'ADMIN' && (
            <button
              className="quiet"
              onClick={() => {
                setShowAdminDashboard(!showAdminDashboard)
                setShowDashboard(false)
              }}
            >
              {showAdminDashboard ? 'Tomato Live' : 'Admin Dashboard'}
            </button>
          )}

          {user && (
            <button className="quiet" onClick={() => save(null)}>
              Log out ({user.role.toLowerCase()})
            </button>
          )}
        </nav>
      </header>

      {showDashboard ? (
        <TestingDashboard onBack={() => setShowDashboard(false)} />
      ) : showAdminDashboard && user?.role === 'ADMIN' ? (
        <AdminDashboard user={user} />
      ) : (
        <main>
          {user ? <Orders user={user} /> : <Auth onLogin={save} />}
        </main>
      )}
    </>
  )
}

createRoot(document.getElementById('root')).render(<App />)
