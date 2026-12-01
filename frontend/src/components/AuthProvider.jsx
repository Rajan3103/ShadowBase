// AuthProvider.jsx — remembers who is logged in and shares it with every component.
// main.jsx wraps the app in <AuthProvider>. Any component can then call useAuth() to get:
//   user   — { email, role, loggedInAt } or null when nobody is logged in
//   login  — async (email, password, role) → the user; throws an Error with a message on failure
//   logout — logs out (the app then shows the login page)
//   signedOut — true right after "Log out" in this tab, so the next login starts on the home
//               page instead of going back to the previous user's page
// The real work (checking passwords, saving the session) is in services/auth.js.
import { createContext, useCallback, useContext, useMemo, useState } from 'react'
import { getSession, login as loginService, logout as logoutService } from '../services/auth.js'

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

  // useMemo: only make a new object when something changed (fewer re-draws).
  const value = useMemo(() => ({ user, signedOut, login, logout }), [user, signedOut, login, logout])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export default AuthProvider
