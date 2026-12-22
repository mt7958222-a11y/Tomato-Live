import { useState } from 'react'
import { createRoot } from 'react-dom/client'
import Auth from './Auth.jsx'
import Orders from './Orders.jsx'
import './styles.css'

function App() {
  const [user, setUser] = useState(() => JSON.parse(sessionStorage.getItem('user') || 'null'))
  const save = u => { u ? sessionStorage.setItem('user', JSON.stringify(u)) : sessionStorage.removeItem('user'); setUser(u) }
  return <>
    <header><strong>Tomato Live</strong>
      {user && <button className="quiet" onClick={() => save(null)}>Log out ({user.role.toLowerCase()})</button>}</header>
    <main>{user ? <Orders user={user} /> : <Auth onLogin={save} />}</main>
  </>
}
createRoot(document.getElementById('root')).render(<App />)
