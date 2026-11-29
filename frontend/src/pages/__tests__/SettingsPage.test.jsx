// SettingsPage.test.jsx — the mock data switch on the Settings page.
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import SettingsPage from '../SettingsPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

describe('SettingsPage', () => {
  it('saves the mock mode switch to localStorage', async () => {
    const user = userEvent.setup()
    renderWithProviders(<SettingsPage />, { route: '/settings' })

    // setup.js turned mock mode on, so the box starts ticked.
    const mockSwitch = screen.getByRole('checkbox', { name: /use mock data/i })
    expect(mockSwitch).toBeChecked()

    await user.click(mockSwitch) // turn it off
    expect(mockSwitch).not.toBeChecked()
    expect(localStorage.getItem('shadowbase.useMock')).toBe('false')

    await user.click(mockSwitch) // and on again
    expect(localStorage.getItem('shadowbase.useMock')).toBe('true')
  })
})
