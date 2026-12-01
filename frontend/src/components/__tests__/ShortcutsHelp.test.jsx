// ShortcutsHelp.test.jsx — the keyboard shortcuts dialog.
// The "?" key is handled by App.jsx (it opens the dialog), so we render the whole App,
// signed in as a client. We start on an unknown address, so only the small 404 page is
// drawn as the page.
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import App from '../../App.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

describe('ShortcutsHelp', () => {
  it('opens with "?" and closes with Esc', async () => {
    const user = userEvent.setup()
    renderWithProviders(<App />, { route: '/does-not-exist', role: 'client' })

    // Closed at the start.
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

    await user.keyboard('?')
    expect(screen.getByRole('dialog', { name: 'Keyboard shortcuts' })).toBeInTheDocument()

    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})
