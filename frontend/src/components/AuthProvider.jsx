// AuthProvider.jsx — remembers who is logged in and shares it with every component.
// main.jsx wraps the app in <AuthProvider>. Any component can then call useAuth() to get:
//   user   — { email, role, loggedInAt } or null when nobody is logged in
//   login  — async (email, password, role) → the user; throws an Error with a message on failure
//   logout — logs out (the app then shows the login page)
//   signedOut — true right after "Log out" in this tab, so the next login starts on the home
//               page instead of going back to the previous user's page
// The real work (checking passwords, saving the session) is in services/auth.js.
// If the backend answers 401 (the login token expired or is no longer valid), api.js fires
// an event; we then log out and show a message, so the login page appears again.
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { getSession, login as loginService, logout as logoutService } from '../services/auth.js'
import { UNAUTHORIZED_EVENT } from '../services/api.js'
import { useToast } from './ToastProvider.jsx'

const AuthContext = createContext({ user: null, signedOut: false, login: async () => null, logout: () => {} })

// The hook components call to get { user, login, logout }.
// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  return useContext(AuthContext)
}

function AuthProvider({ children }) {
  // Start with the saved session, so a page refresh keeps you logged in.
  const [user, setUser] = useState(getSession)
  const [signedOut, setSignedOut] = useState(false)

  const login = useCallback(async (email, password, role) => {
    const session = await loginService(email, password, role) // throws on a wrong password
    setUser(session)
    setSignedOut(false)
    return session
  }, [])

  const logout = useCallback(() => {
    logoutService()
    setUser(null)
    setSignedOut(true)
  }, [])

  // The backend said "not signed in" (401): the token expired or the backend was restarted
  // with another secret. Only backend logins have a token, so local logins are left alone.
  const toast = useToast()
  useEffect(() => {
    function handleUnauthorized() {
      const session = getSession() // null if the token has expired
      if (session && session.source !== 'server') return // a mock-mode login: not affected
      logoutService()
      setUser(null)
      toast.error('Your session has ended. Please sign in again.')
    }
    window.addEventListener(UNAUTHORIZED_EVENT, handleUnauthorized)
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, handleUnauthorized)
  }, [toast])

  // useMemo: only make a new object when something changed (fewer re-draws).
  const value = useMemo(() => ({ user, signedOut, login, logout }), [user, signedOut, login, logout])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export default AuthProvider
