// NotFoundPage.test.jsx — the 404 page shown for an unknown address.
import { describe, it, expect } from 'vitest'
import { screen } from '@testing-library/react'
import NotFoundPage from '../NotFoundPage.jsx'
import { renderWithProviders } from '../../test/utils.jsx'

describe('NotFoundPage', () => {
  it('shows the unknown address and links to the main pages', () => {
    renderWithProviders(<NotFoundPage />, { route: '/does-not-exist' })

    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
    expect(screen.getByText('/does-not-exist')).toBeInTheDocument()

    // Each link should point to the right page.
    expect(screen.getByRole('link', { name: 'SQL Editor' })).toHaveAttribute('href', '/editor')
    expect(screen.getByRole('link', { name: 'Sandboxes' })).toHaveAttribute('href', '/sandboxes')
    expect(screen.getByRole('link', { name: 'Dashboard' })).toHaveAttribute('href', '/dashboard')
  })
})
