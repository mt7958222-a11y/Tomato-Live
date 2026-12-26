import { useState } from 'react'
import { createRoot } from 'react-dom/client'
import Auth from './Auth.jsx'
import Orders from './Orders.jsx'
import TestingDashboard from './TestingDashboard.jsx'
import './styles.css'

export function App() {
  const [user, setUser] = useState(() =>
    JSON.parse(sessionStorage.getItem('user') || 'null')
  )

  const [showDashboard, setShowDashboard] = useState(false)

  const save = (u) => {
    if (u) {
      sessionStorage.setItem('user', JSON.stringify(u))
    } else {
      sessionStorage.removeItem('user')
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
            onClick={() => setShowDashboard(!showDashboard)}
          >
            {showDashboard ? 'Tomato Live' : 'Testing Dashboard'}
          </button>

          {user && (
            <button className="quiet" onClick={() => save(null)}>
              Log out ({user.role.toLowerCase()})
            </button>
          )}
        </nav>
      </header>

      {showDashboard ? (
        <TestingDashboard onBack={() => setShowDashboard(false)} />
      ) : (
        <main>
          {user ? <Orders user={user} /> : <Auth onLogin={save} />}
        </main>
      )}
    </>
  )
}

createRoot(document.getElementById('root')).render(<App />)