// OverviewPage.test.jsx — the Overview page and its Quick start checklist.
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import OverviewPage from '../OverviewPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

// The six Quick start steps, in order.
const STEPS = [
  'Start Docker services',
  'Create a sandbox',
  'Add a PostgreSQL container',
  'Run a query',
  'Load the demo script and click Check Risk',
  'Watch the dashboard',
]

describe('OverviewPage', () => {
  it('shows the heading and the six Quick start steps', () => {
    renderWithProviders(<OverviewPage />, { route: '/overview' })

    expect(screen.getByRole('heading', { level: 2, name: /ShadowBase/ })).toBeInTheDocument()
    for (const step of STEPS) {
      expect(screen.getByRole('checkbox', { name: step })).toBeInTheDocument()
    }
    expect(screen.getByText('0 of 6 done')).toBeInTheDocument()
  })

  it('ticking a step updates the count and saves it', async () => {
    const user = userEvent.setup()
    renderWithProviders(<OverviewPage />, { route: '/overview' })

    await user.click(screen.getByRole('checkbox', { name: 'Create a sandbox' }))

    expect(screen.getByText('1 of 6 done')).toBeInTheDocument()
    expect(JSON.parse(localStorage.getItem('shadowbase.quickstart'))).toEqual(['sandbox'])
  })
})
