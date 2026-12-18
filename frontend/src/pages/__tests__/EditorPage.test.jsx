// EditorPage.test.jsx — the SQL Editor in mock mode (no backend).
// Monaco is replaced by a plain <textarea data-testid="monaco"> (see src/test/setup.js).
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import EditorPage from '../EditorPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

describe('EditorPage', () => {
  it('runs a query and shows the rows', async () => {
    const user = userEvent.setup()
    renderWithProviders(<EditorPage />, { route: '/editor', role: 'client' })

    const editor = screen.getByTestId('monaco')
    await user.clear(editor)
    await user.type(editor, 'SELECT * FROM customers;')
    await user.click(screen.getByRole('button', { name: 'Run' }))

    // The mock query answers after ~0.5 s with 3 customers.
    expect(await screen.findByText('3 rows', {}, { timeout: 3000 })).toBeInTheDocument()
    expect(screen.getByRole('cell', { name: 'asha@example.com' })).toBeInTheDocument()
  })

  it('Check Risk on a demo script finds the dropped table', async () => {
    const user = userEvent.setup()
    renderWithProviders(<EditorPage />, { route: '/editor', role: 'client' })

    await user.selectOptions(screen.getByRole('combobox', { name: 'Demo scripts' }), 'demo_8_breaking_merge_profiles')
    expect(screen.getByTestId('monaco').value).toMatch(/DROP TABLE customer_profiles/)

    await user.click(screen.getByRole('button', { name: 'Check Risk' }))

    // The demo drops a table that live traffic still uses: a high-risk finding appears.
    expect(
      (await screen.findAllByText(/Dropping table "customer_profiles"/, {}, { timeout: 3000 })).length,
    ).toBeGreaterThan(0)
  })
})
