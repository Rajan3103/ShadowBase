// ErrorConsole.test.jsx — the live SQL error console on the Dashboard.
// ErrorConsole takes no props: it calls subscribeToErrors(onError) itself.
// We replace subscribeToErrors with a fake that keeps the onError function, so the test
// can "send" errors whenever it wants with sendError(...).
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, act } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ErrorConsole from '../ErrorConsole.jsx'

// vi.hoisted runs before the imports above, so the fake below can use "listener".
const listener = vi.hoisted(() => ({ onError: null }))

// Replace the real metrics service with a fake one (only for this test file).
vi.mock('../../services/metrics.js', () => ({
  subscribeToErrors: (onError) => {
    listener.onError = onError
    return () => {
      listener.onError = null // the unsubscribe function
    }
  },
}))

// Sends one error to the console. act() tells React to finish updating the screen.
function sendError(error) {
  act(() => listener.onError(error))
}

const insertError = {
  id: 'e1',
  ts: Date.now(),
  table: 'customers',
  operation: 'INSERT',
  sqlState: '42703',
  message: 'column "phone" does not exist',
}
const deleteError = {
  id: 'e2',
  ts: Date.now(),
  table: 'orders',
  operation: 'DELETE',
  sqlState: '23503',
  message: 'violates foreign key constraint',
}

beforeEach(() => {
  listener.onError = null
})

describe('ErrorConsole', () => {
  it('shows the errors it receives', () => {
    render(<ErrorConsole />)
    expect(screen.getByText('Waiting for errors...')).toBeInTheDocument()

    sendError(insertError)
    sendError(deleteError)

    expect(screen.getByText('column "phone" does not exist')).toBeInTheDocument()
    expect(screen.getByText('violates foreign key constraint')).toBeInTheDocument()
    expect(screen.getByText('2 errors')).toBeInTheDocument()
  })

  it('"Clear" empties the console', async () => {
    const user = userEvent.setup()
    render(<ErrorConsole />)
    sendError(insertError)

    await user.click(screen.getByRole('button', { name: 'Clear' }))

    expect(screen.queryByText('column "phone" does not exist')).not.toBeInTheDocument()
    expect(screen.getByText('Waiting for errors...')).toBeInTheDocument()
    expect(screen.getByText('0 errors')).toBeInTheDocument()
  })

  it('the text filter hides lines that do not match', async () => {
    const user = userEvent.setup()
    render(<ErrorConsole />)
    sendError(insertError)
    sendError(deleteError)

    await user.type(screen.getByPlaceholderText(/filter/i), 'phone')

    expect(screen.getByText('column "phone" does not exist')).toBeInTheDocument()
    expect(screen.queryByText('violates foreign key constraint')).not.toBeInTheDocument()
  })

  it('the operation filter shows only that operation', async () => {
    const user = userEvent.setup()
    render(<ErrorConsole />)
    sendError(insertError)
    sendError(deleteError)

    // The only drop-down list in the console is the operation filter.
    await user.selectOptions(screen.getByRole('combobox'), 'DELETE')

    expect(screen.getByText('violates foreign key constraint')).toBeInTheDocument()
    expect(screen.queryByText('column "phone" does not exist')).not.toBeInTheDocument()
  })
})
