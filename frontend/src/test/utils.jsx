// utils.jsx — helpers shared by the component and page tests.
//
// Most of our components need two things around them to work:
//   - a router (they use <Link>, useLocation or useNavigate)
//   - the ToastProvider (they call useToast() to show pop-up messages)
// main.jsx adds these for the real app. In tests we add them with renderWithProviders.
import { render } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import ToastProvider from '../components/ToastProvider.jsx'

// Renders "ui" inside a router and the ToastProvider.
//   route — the address the test starts at, e.g. "/settings" (default "/").
// MemoryRouter keeps the address in memory instead of the browser's address bar.
// Returns the same things as Testing Library's render (screen queries, unmount, ...).
export function renderWithProviders(ui, { route = '/' } = {}) {
  return render(
    <MemoryRouter initialEntries={[route]}>
      <ToastProvider>{ui}</ToastProvider>
    </MemoryRouter>,
  )
}
