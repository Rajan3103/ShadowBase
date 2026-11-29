// ResultsTable.test.jsx — the table under the SQL editor.
// It shows one of three things: an error box, an "empty" message, or a table of rows.
import { describe, it, expect } from 'vitest'
import { render, screen } from '@testing-library/react'
import ResultsTable from '../ResultsTable.jsx'

describe('ResultsTable', () => {
  it('shows the empty message when there are no rows', () => {
    render(<ResultsTable columns={[]} rows={[]} error={null} />)
    expect(screen.getByText(/no results yet/i)).toBeInTheDocument()
  })

  it('shows the column headers, the cells and the row count', () => {
    render(
      <ResultsTable
        columns={['id', 'name']}
        rows={[
          [1, 'Asha'],
          [2, 'Ravi'],
        ]}
        error={null}
      />,
    )
    expect(screen.getByRole('columnheader', { name: 'id' })).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: 'name' })).toBeInTheDocument()
    expect(screen.getByRole('cell', { name: 'Ravi' })).toBeInTheDocument()
    expect(screen.getByText('2 rows')).toBeInTheDocument()
  })

  it('shows the error instead of the table', () => {
    render(<ResultsTable columns={['id']} rows={[[1]]} error='column "email" does not exist' />)
    expect(screen.getByText('column "email" does not exist')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })
})
