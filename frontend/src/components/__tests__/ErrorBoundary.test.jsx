// ErrorBoundary.test.jsx — the "Something went wrong" screen shown when a page crashes.
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ErrorBoundary from '../ErrorBoundary.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

// A child that crashes while "shouldThrow.value" is true. The test turns it off before
// clicking "Try again", to check that the boundary draws the child again.
const shouldThrow = { value: true }
function Bomb() {
  if (shouldThrow.value) throw new Error('Boom!')
  return <p>The page works again</p>
}

beforeEach(() => {
  shouldThrow.value = true
  // React and our boundary log the crash with console.error. That is expected here, so we
  // hide it to keep the test output clean.
  vi.spyOn(console, 'error').mockImplementation(() => {})
})

// Put the real console.error back after each test.
afterEach(() => {
  vi.restoreAllMocks()
})

describe('ErrorBoundary', () => {
  it('shows the error screen when a child throws, and "Try again" draws it again', async () => {
    const user = userEvent.setup()
    // ErrorBoundary contains a <Link>, so it needs a router: renderWithProviders adds one.
    renderWithProviders(
      <ErrorBoundary>
        <Bomb />
      </ErrorBoundary>,
    )

    expect(screen.getByRole('alert')).toHaveTextContent(/something went wrong/i)
    expect(screen.getByText('Boom!')).toBeInTheDocument()

    shouldThrow.value = false // the "bug" is fixed
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(screen.getByText('The page works again')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})
