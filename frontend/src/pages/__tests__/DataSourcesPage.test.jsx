// DataSourcesPage.test.jsx — the admin's data source list in mock mode (no backend).
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import DataSourcesPage from '../DataSourcesPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

describe('DataSourcesPage', () => {
  it('lists the saved connections', async () => {
    renderWithProviders(<DataSourcesPage />, { route: '/datasources', role: 'admin' })

    expect(screen.getByRole('heading', { name: 'Data Sources' })).toBeInTheDocument()
    expect(await screen.findByText('shop_primary', {}, { timeout: 3000 })).toBeInTheDocument()
    expect(screen.getByText('legacy_prod')).toBeInTheDocument()
  })

  it('"Test all" reports how many connections work', async () => {
    const user = userEvent.setup()
    renderWithProviders(<DataSourcesPage />, { route: '/datasources', role: 'admin' })
    await screen.findByText('shop_primary', {}, { timeout: 3000 })

    await user.click(screen.getByRole('button', { name: /Test all/ }))

    // One of the four mock connections is set up to fail.
    // (The summary shows it on the page, and a pop-up message repeats it.)
    expect((await screen.findAllByText(/3 of 4 connected/, {}, { timeout: 8000 })).length).toBeGreaterThan(0)
  }, 15000)
})
