// UsersPage.backend.test.jsx — the Users page with the real backend (mock data off).
// The backend calls (listUsers / createUser) are fakes, so no server is needed.
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('../../services/api.js', async (importOriginal) => ({
  ...(await importOriginal()),
  listUsers: vi.fn(),
  createUser: vi.fn(),
  deleteUser: vi.fn(),
  resetUserPassword: vi.fn(),
}))

import { listUsers, createUser, deleteUser, resetUserPassword } from '../../services/api.js'
import UsersPage from '../UsersPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

const backendUsers = [
  { id: '1', emailId: 'admin@shadowbase.dev', role: 'ADMIN', createdAt: '2026-12-01T10:00:00' },
  { id: '2', emailId: 'client@shadowbase.dev', role: 'CLIENT', createdAt: '2026-12-01T10:00:00' },
]

beforeEach(() => {
  localStorage.setItem('shadowbase.useMock', 'false')
  listUsers.mockReset().mockResolvedValue(backendUsers)
  createUser.mockReset().mockResolvedValue({ id: '3', emailId: 'priya@company.com', role: 'CLIENT' })
  deleteUser.mockReset().mockResolvedValue(undefined)
  resetUserPassword.mockReset().mockResolvedValue(undefined)
})

describe('UsersPage (backend accounts)', () => {
  it('lists the backend accounts with their roles, Delete and Reset password', async () => {
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })

    const table = screen.getByRole('table')
    expect(await within(table).findByText('client@shadowbase.dev')).toBeInTheDocument()
    expect(within(table).getByText('admin')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Delete client@shadowbase.dev' })).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Reset password of client@shadowbase.dev' })).toBeInTheDocument()
    // The signed-in admin can't delete themselves.
    expect(screen.getByRole('button', { name: 'Delete admin@shadowbase.dev' })).toBeDisabled()
    expect(screen.getByText(/These are the backend accounts/)).toBeInTheDocument()
  })

  it('deletes a backend account after confirming', async () => {
    const user = userEvent.setup()
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })
    await screen.findByText('client@shadowbase.dev')

    await user.click(screen.getByRole('button', { name: 'Delete client@shadowbase.dev' }))

    expect(deleteUser).toHaveBeenCalledWith('2')
    // The reload starts a moment after the backend answers, so wait for it.
    await waitFor(() => expect(listUsers).toHaveBeenCalledTimes(2)) // reloaded
    window.confirm.mockRestore()
  })

  it('shows the backend message when a delete is refused', async () => {
    const user = userEvent.setup()
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    deleteUser.mockRejectedValue({ response: { status: 409, data: { message: 'This user still owns sandboxes.' } } })
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })
    await screen.findByText('client@shadowbase.dev')

    await user.click(screen.getByRole('button', { name: 'Delete client@shadowbase.dev' }))

    expect(await screen.findByText('This user still owns sandboxes.')).toBeInTheDocument()
    window.confirm.mockRestore()
  })

  it('resets a password with the new value typed in the prompt', async () => {
    const user = userEvent.setup()
    vi.spyOn(window, 'prompt').mockReturnValue('brand-new-1')
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })
    await screen.findByText('client@shadowbase.dev')

    await user.click(screen.getByRole('button', { name: 'Reset password of client@shadowbase.dev' }))

    expect(resetUserPassword).toHaveBeenCalledWith('2', 'brand-new-1')
    window.prompt.mockRestore()
  })

  it('creates an account on the backend with the chosen role', async () => {
    const user = userEvent.setup()
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })
    await screen.findByText('client@shadowbase.dev')

    await user.type(screen.getByLabelText('Email'), 'Priya@Company.com')
    await user.type(screen.getByLabelText('Password'), 'secret99')
    await user.click(screen.getByRole('button', { name: 'Add account' }))

    expect(createUser).toHaveBeenCalledWith('priya@company.com', 'secret99', 'CLIENT')
    // The reload starts a moment after the backend answers, so wait for it.
    await waitFor(() => expect(listUsers).toHaveBeenCalledTimes(2)) // loaded again after adding
  })

  it('does not send an email that already exists', async () => {
    const user = userEvent.setup()
    renderWithProviders(<UsersPage />, { route: '/users', role: 'admin' })
    await screen.findByText('client@shadowbase.dev')

    await user.type(screen.getByLabelText('Email'), 'client@shadowbase.dev')
    await user.type(screen.getByLabelText('Password'), 'secret99')
    await user.click(screen.getByRole('button', { name: 'Add account' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(/already exists/)
    expect(createUser).not.toHaveBeenCalled()
  })
})
