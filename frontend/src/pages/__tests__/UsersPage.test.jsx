// UsersPage.test.jsx — the admin page for login accounts.
import { describe, it, expect } from 'vitest'
import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import UsersPage from '../UsersPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

describe('UsersPage', () => {
  it('lists the accounts and blocks deleting yourself', () => {
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })

    const table = screen.getByRole('table')
    expect(within(table).getByText('client@shadowbase.dev')).toBeInTheDocument()
    // The signed-in admin can't delete their own account.
    expect(screen.getByRole('button', { name: 'Delete admin@shadowbase.dev' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Delete client@shadowbase.dev' })).toBeEnabled()
  })

  it('adds a new client account to the list', async () => {
    const user = userEvent.setup()
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })

    await user.type(screen.getByLabelText('Email'), 'priya@company.com')
    await user.type(screen.getByLabelText('Password'), 'secret99')
    await user.click(screen.getByRole('button', { name: 'Add account' }))

    expect(await within(screen.getByRole('table')).findByText('priya@company.com')).toBeInTheDocument()
  })

  it('shows an error for a too-short password', async () => {
    const user = userEvent.setup()
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })

    await user.type(screen.getByLabelText('Email'), 'priya@company.com')
    await user.type(screen.getByLabelText('Password'), '123')
    await user.click(screen.getByRole('button', { name: 'Add account' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(/6 characters/)
  })
})
