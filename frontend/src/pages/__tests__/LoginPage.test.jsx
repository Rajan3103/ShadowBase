// LoginPage.test.jsx — signing in, role tabs, and what each role can see afterwards.
// We render the whole App, so the login gate, the Sidebar and the role guard are all real.
// Tests start on an unknown address (the small 404 page) to keep the pages after login light.
import { describe, it, expect } from 'vitest'
import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import App from '../../App.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

// Types an email and password into the login form and presses the sign-in button.
async function signIn(user, email, password) {
  await user.type(screen.getByLabelText('Email'), email)
  await user.type(screen.getByLabelText('Password'), password)
  await user.click(screen.getByRole('button', { name: /^sign in as/i }))
}

describe('LoginPage', () => {
  it('shows the login page when nobody is signed in', () => {
    renderWithProviders(<App />, { route: '/dashboard' })
    expect(screen.getByRole('heading', { name: 'ShadowBase' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Client' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.queryByRole('navigation', { name: 'Sidebar' })).not.toBeInTheDocument() // no sidebar yet
  })

  it('signs a client in and shows only the client pages', async () => {
    const user = userEvent.setup()
    renderWithProviders(<App />, { route: '/does-not-exist' })

    await signIn(user, 'client@shadowbase.dev', 'client123')

    // Back on the page we wanted (the 404 page), now with the sidebar.
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
    const sidebar = within(screen.getByRole('navigation', { name: 'Sidebar' }))
    expect(sidebar.getAllByRole('link').map((link) => link.textContent)).toEqual([
      'SQL Editor',
      'Sandboxes',
      'Dashboard',
      'My account',
    ])
    expect(screen.getByText('client@shadowbase.dev')).toBeInTheDocument()
  })

  it('shows an error for a wrong password', async () => {
    const user = userEvent.setup()
    renderWithProviders(<App />, { route: '/does-not-exist' })

    await signIn(user, 'client@shadowbase.dev', 'wrong-password')

    expect(await screen.findByRole('alert')).toHaveTextContent('Wrong email or password.')
  })

  it('refuses a client account on the Admin tab', async () => {
    const user = userEvent.setup()
    renderWithProviders(<App />, { route: '/does-not-exist' })

    await user.click(screen.getByRole('tab', { name: 'Admin' }))
    await signIn(user, 'client@shadowbase.dev', 'client123')

    expect(await screen.findByRole('alert')).toHaveTextContent(/client account/i)
  })

  it('"Fill in" puts the demo account for the chosen tab into the form', async () => {
    const user = userEvent.setup()
    renderWithProviders(<App />, { route: '/login' })

    await user.click(screen.getByRole('tab', { name: 'Admin' }))
    await user.click(screen.getByRole('button', { name: 'Fill in' }))

    expect(screen.getByLabelText('Email')).toHaveValue('admin@shadowbase.dev')
    expect(screen.getByLabelText('Password')).toHaveValue('admin123')
  })

  it('Log out returns to the login page', async () => {
    const user = userEvent.setup()
    renderWithProviders(<App />, { route: '/does-not-exist', role: 'admin' })

    await user.click(screen.getByRole('button', { name: 'Log out' }))

    expect(screen.getByRole('tab', { name: 'Admin' })).toBeInTheDocument()
    expect(localStorage.getItem('shadowbase.session')).toBeNull()
  })

  it('after Log out, the next person starts on the SQL Editor, not the old page', async () => {
    const user = userEvent.setup()
    // A client is on an admin page ("Admins only") and logs out.
    renderWithProviders(<App />, { route: '/users', role: 'client' })
    await user.click(screen.getByRole('button', { name: 'Log out' }))

    // An admin signs in: they must land on the SQL Editor, not on /users.
    await user.click(screen.getByRole('tab', { name: 'Admin' }))
    await signIn(user, 'admin@shadowbase.dev', 'admin123')

    const sidebar = within(await screen.findByRole('navigation', { name: 'Sidebar' }))
    expect(sidebar.getByRole('link', { name: 'SQL Editor' })).toHaveAttribute('aria-current', 'page')
  })

  it('the switch at the bottom changes between mock data and the real backend', async () => {
    const user = userEvent.setup()
    renderWithProviders(<App />, { route: '/login' })

    // setup.js turns mock data on.
    expect(screen.getByText(/Mock data is on/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Use the real backend' }))
    expect(localStorage.getItem('shadowbase.useMock')).toBe('false')
    expect(screen.getByText(/Signing in with the backend/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Switch to mock data' }))
    expect(localStorage.getItem('shadowbase.useMock')).toBe('true')
  })
})

describe('role access', () => {
  it('a client opening an admin page sees "Admins only"', () => {
    renderWithProviders(<App />, { route: '/settings', role: 'client' })
    expect(screen.getByRole('heading', { name: 'Admins only' })).toBeInTheDocument()
  })

  it('an admin sees the admin links and can open the Users page', async () => {
    renderWithProviders(<App />, { route: '/users', role: 'admin' })
    // The Users page is loaded lazily (its own file), so wait for it with findBy.
    expect(await screen.findByRole('heading', { name: 'Users', level: 2 })).toBeInTheDocument()
    const sidebar = within(screen.getByRole('navigation', { name: 'Sidebar' }))
    expect(sidebar.getAllByRole('link').map((link) => link.textContent)).toEqual([
      'SQL Editor',
      'Sandboxes',
      'Dashboard',
      'Data Sources',
      'Users',
      'Settings',
      'My account',
    ])
  })
})
