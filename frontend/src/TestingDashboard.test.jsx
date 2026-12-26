import { render, screen, fireEvent } from '@testing-library/react'
import { beforeEach, afterEach, describe, expect, it, vi } from 'vitest'
import TestingDashboard from './TestingDashboard.jsx'

const backendData = {
  generatedAt: '2026-12-26T10:00:00Z',
  metrics: {
    instruction: { covered: 430, total: 2372, percentage: 18.13 },
    branch: { covered: 65, total: 185, percentage: 35.14 },
    line: { covered: 57, total: 513, percentage: 11.11 },
    method: { covered: 21, total: 98, percentage: 21.43 },
    class: { covered: 9, total: 31, percentage: 29.03 }
  },
  files: [
    {
      file: 'com.tomato.live.auth.AuthController.java',
      covered: 6,
      total: 25,
      percentage: 24
    }
  ]
}

const frontendData = {
  generatedAt: '2026-12-26T10:00:00Z',
  metrics: {
    statements: { covered: 109, total: 126, pct: 86.5 },
    branches: { covered: 88, total: 92, pct: 95.65 },
    functions: { covered: 15, total: 16, pct: 93.75 },
    lines: { covered: 109, total: 126, pct: 86.5 }
  },
  files: [
    {
      file: 'src/Auth.jsx',
      statements: 100,
      branches: 92,
      functions: 100,
      lines: 100
    }
  ]
}

function mockSuccessfulFetch() {
  vi.stubGlobal(
    'fetch',
    vi.fn((url) => {
      if (url.includes('backend.json')) {
        return Promise.resolve({
          ok: true,
          json: () => Promise.resolve(backendData)
        })
      }

      return Promise.resolve({
        ok: true,
        json: () => Promise.resolve(frontendData)
      })
    })
  )
}

describe('TestingDashboard', () => {
  beforeEach(() => {
    mockSuccessfulFetch()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('shows loading state initially', () => {
    vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})))

    render(<TestingDashboard onBack={vi.fn()} />)

    expect(screen.getByText('Loading coverage reports...')).toBeInTheDocument()
  })

  it('renders backend and frontend coverage reports', async () => {
    render(<TestingDashboard onBack={vi.fn()} />)

    expect(await screen.findByText('Testing & Code Coverage')).toBeInTheDocument()
    expect(screen.getByText('Backend Coverage — Java / Spring Boot')).toBeInTheDocument()
    expect(screen.getByText('Frontend Coverage — React / Vitest')).toBeInTheDocument()
    expect(screen.getByText('18.13%')).toBeInTheDocument()
    expect(screen.getByText('95.65%')).toBeInTheDocument()
  })

  it('renders backend and frontend file details', async () => {
    render(<TestingDashboard onBack={vi.fn()} />)

    expect(
      await screen.findByText('com.tomato.live.auth.AuthController.java')
    ).toBeInTheDocument()

    expect(screen.getByText('src/Auth.jsx')).toBeInTheDocument()
  })

  it('displays test suite summaries', async () => {
  render(<TestingDashboard onBack={vi.fn()} />)

  expect(await screen.findByText('27 passed')).toBeInTheDocument()
  expect(screen.getByText('40 passed')).toBeInTheDocument()
  expect(screen.getByText('2 active')).toBeInTheDocument()
})

  it('calls onBack when back button is clicked', async () => {
    const onBack = vi.fn()

    render(<TestingDashboard onBack={onBack} />)

    await screen.findByText('Testing & Code Coverage')

    fireEvent.click(
      screen.getByRole('button', { name: /Back to Tomato Live/i })
    )

    expect(onBack).toHaveBeenCalledOnce()
  })

  it('displays an error when backend report cannot load', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() =>
        Promise.resolve({
          ok: false,
          json: () => Promise.resolve({})
        })
      )
    )

    render(<TestingDashboard onBack={vi.fn()} />)

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Backend coverage report unavailable'
    )
  })

  it('displays an error when fetching reports fails', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.reject(new Error('Network error')))
    )

    render(<TestingDashboard onBack={vi.fn()} />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Network error')
  })
it('covers missing metrics, missing files and default metric values', async () => {
  const backend = {
    generatedAt: '2026-12-26T10:00:00Z',
    metrics: {
      instruction: {
        percentage: 0,
        covered: null,
        total: null
      }
    }
  }

  const frontend = {
    generatedAt: '2026-12-26T10:00:00Z',
    metrics: {
      statements: {
        pct: 0,
        covered: null,
        total: null
      }
    }
  }

  vi.stubGlobal('fetch', vi.fn(url =>
    Promise.resolve({
      ok: true,
      json: () => Promise.resolve(
        url.includes('backend.json') ? backend : frontend
      )
    })
  ))

  render(<TestingDashboard onBack={vi.fn()} />)

  expect(await screen.findByText('Testing & Code Coverage')).toBeInTheDocument()
  expect(screen.getAllByText('0.00%')).toHaveLength(2)
  expect(screen.getAllByText('- covered / - total')).toHaveLength(2)
  expect(screen.getAllByText('No file coverage data available.')).toHaveLength(2)
})

it('covers high, medium and low coverage percentage ranges', async () => {
  const backend = {
    ...backendData,
    metrics: {
      instruction: { covered: 80, total: 100, percentage: 80 },
      branch: { covered: 60, total: 100, percentage: 60 },
      line: { covered: 49, total: 100, percentage: 49 }
    },
    files: [
      {
        file: 'LowCoverage.java',
        covered: 49,
        total: 100,
        percentage: 49
      }
    ]
  }

  const frontend = {
    ...frontendData,
    metrics: {
      statements: { covered: 80, total: 100, pct: 80 },
      branches: { covered: 60, total: 100, pct: 60 },
      functions: { covered: 49, total: 100, pct: 49 },
      lines: { covered: 120, total: 100, pct: 120 }
    }
  }

  vi.stubGlobal('fetch', vi.fn(url =>
    Promise.resolve({
      ok: true,
      json: () => Promise.resolve(
        url.includes('backend.json') ? backend : frontend
      )
    })
  ))

  render(<TestingDashboard onBack={vi.fn()} />)

  expect(await screen.findByText('Testing & Code Coverage')).toBeInTheDocument()

  expect(screen.getAllByText('80.00%').length).toBeGreaterThan(0)
  expect(screen.getAllByText('60.00%').length).toBeGreaterThan(0)
  expect(screen.getAllByText('49.00%').length).toBeGreaterThan(0)
  expect(screen.getByText('120.00%')).toBeInTheDocument()
  expect(screen.getByText('LowCoverage.java')).toBeInTheDocument()
})
})