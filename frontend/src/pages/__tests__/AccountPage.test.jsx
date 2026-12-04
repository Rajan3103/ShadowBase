// AccountPage.test.jsx — changing your own password (mock mode: the browser account).
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import AccountPage from '../AccountPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'
import { login } from '../../services/auth.js'

// Fills the three password boxes and presses the button.
async function changePassword(user, current, next, repeat = next) {
  await user.type(screen.getByLabelText('Current password'), current)
  await user.type(screen.getByLabelText('New password'), next)
  await user.type(screen.getByLabelText('Repeat new password'), repeat)
  await user.click(screen.getByRole('button', { name: 'Change password' }))
}

describe('AccountPage', () => {
  it('shows who is signed in', () => {
    renderWithProviders(<AccountPage />, { route: '/account', role: 'client' })
    expect(screen.getByText('client@shadowbase.dev')).toBeInTheDocument()
  })

  it('changes the password, and the new one works for the next login', async () => {
    const user = userEvent.setup()
    renderWithProviders(<AccountPage />, { route: '/account', role: 'client' })

    await changePassword(user, 'client123', 'brand-new-1')

    expect(await screen.findByText('Password changed')).toBeInTheDocument()
    await expect(login('client@shadowbase.dev', 'brand-new-1', 'client')).resolves.toMatchObject({ role: 'client' })
    await expect(login('client@shadowbase.dev', 'client123', 'client')).rejects.toThrow()
  })

  it('refuses a wrong current password', async () => {
    const user = userEvent.setup()
    renderWithProviders(<AccountPage />, { route: '/account', role: 'client' })

    await changePassword(user, 'nope', 'brand-new-1')

    expect(await screen.findByRole('alert')).toHaveTextContent('The current password is wrong.')
  })

  it('refuses two different new passwords', async () => {
    const user = userEvent.setup()
    renderWithProviders(<AccountPage />, { route: '/account', role: 'client' })

    await changePassword(user, 'client123', 'brand-new-1', 'brand-new-2')

    expect(screen.getByRole('alert')).toHaveTextContent('not the same')
  })
})
