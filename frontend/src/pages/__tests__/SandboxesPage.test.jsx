// SandboxesPage.test.jsx — listing and creating sandboxes in mock mode (no backend).
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import SandboxesPage from '../SandboxesPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

describe('SandboxesPage', () => {
  it('shows the demo sandbox and creates a new one', async () => {
    const user = userEvent.setup()
    renderWithProviders(<SandboxesPage />, { route: '/sandboxes', role: 'client' })

    // Mock mode starts with one example sandbox.
    expect(await screen.findByText('demo-sandbox', {}, { timeout: 3000 })).toBeInTheDocument()

    await user.type(screen.getByPlaceholderText('New sandbox name'), 'my-migration-test')
    await user.click(screen.getByRole('button', { name: 'Create sandbox' }))

    expect(await screen.findByText('my-migration-test', {}, { timeout: 3000 })).toBeInTheDocument()
  })

  it('cannot create a sandbox without a name', () => {
    renderWithProviders(<SandboxesPage />, { route: '/sandboxes', role: 'client' })
    expect(screen.getByRole('button', { name: 'Create sandbox' })).toBeDisabled()
  })
})
