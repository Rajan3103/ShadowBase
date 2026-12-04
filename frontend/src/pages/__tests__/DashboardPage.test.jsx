// DashboardPage.test.jsx — the dashboard with mock data (the default data source).
// Mock metrics arrive every 2 seconds, so the second test waits a little.
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import DashboardPage from '../DashboardPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

describe('DashboardPage', () => {
  it('shows the title, the "Mock data" badge and the CDC pipeline', () => {
    renderWithProviders(<DashboardPage />, { route: '/dashboard', role: 'client' })

    expect(screen.getByRole('heading', { name: 'Dashboard' })).toBeInTheDocument()
    expect(screen.getByText('Mock data')).toBeInTheDocument()
    expect(screen.getByText(/CDC pipeline/i)).toBeInTheDocument()
  })

  it('fills the metric cards when the first update arrives', async () => {
    renderWithProviders(<DashboardPage />, { route: '/dashboard', role: 'client' })

    expect(await screen.findByText('Queries Replayed', {}, { timeout: 4000 })).toBeInTheDocument()
    expect(screen.getByText('Error Rate (%)')).toBeInTheDocument()
  })
})
