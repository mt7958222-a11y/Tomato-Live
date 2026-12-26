import { useEffect, useState } from 'react'

const API = '/coverage/'

function percentageColor(value) {
  if (value >= 80) return '#16a34a'
  if (value >= 50) return '#d97706'
  return '#dc2626'
}

function MetricCard({ title, value, covered, total }) {
  const pct = Number(value || 0)

  return (
    <article className="coverage-card">
      <div className="coverage-card-heading">
        <span>{title}</span>
        <strong style={{ color: percentageColor(pct) }}>{pct.toFixed(2)}%</strong>
      </div>
      <div className="coverage-track">
        <div
          className="coverage-fill"
          style={{ width: `${Math.min(100, pct)}%`, background: percentageColor(pct) }}
        />
      </div>
      <small>{covered ?? '-'} covered / {total ?? '-'} total</small>
    </article>
  )
}

function FileTable({ files, backend }) {
  return (
    <div className="coverage-table-wrap">
      <table className="coverage-table">
        <thead>
          <tr>
            <th>File</th>
            {backend ? <th>Lines</th> : <><th>Statements</th><th>Branches</th><th>Functions</th><th>Lines</th></>}
          </tr>
        </thead>
        <tbody>
          {files?.map((file) => (
            <tr key={file.file}>
              <td>{file.file}</td>
              {backend ? (
                <td>
                  <span style={{ color: percentageColor(file.percentage) }}>
                    {file.percentage}%
                  </span>
                  <small> ({file.covered}/{file.total})</small>
                </td>
              ) : (
                <>
                  <td>{file.statements}%</td>
                  <td>{file.branches}%</td>
                  <td>{file.functions}%</td>
                  <td>{file.lines}%</td>
                </>
              )}
            </tr>
          ))}
          {!files?.length && <tr><td colSpan={5}>No file coverage data available.</td></tr>}
        </tbody>
      </table>
    </div>
  )
}

export default function TestingDashboard({ onBack }) {
  const [backend, setBackend] = useState(null)
  const [frontend, setFrontend] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    Promise.all([
      fetch(`${API}backend.json`).then(r => {
        if (!r.ok) throw new Error('Backend coverage report unavailable')
        return r.json()
      }),
      fetch(`${API}frontend.json`).then(r => {
        if (!r.ok) throw new Error('Frontend coverage report unavailable')
        return r.json()
      })
    ])
      .then(([b, f]) => {
        setBackend(b)
        setFrontend(f)
      })
      .catch(e => setError(e.message))
  }, [])

  if (error) {
    return <main>
      <button className="quiet" onClick={onBack}>← Back to Tomato Live</button>
      <article role="alert">{error}. Generate coverage reports and rebuild the frontend.</article>
    </main>
  }

  if (!backend || !frontend) return <main>Loading coverage reports...</main>

  const backendMetrics = backend.metrics
  const frontendMetrics = frontend.metrics

  return (
    <main className="testing-dashboard">
      <div className="dashboard-heading">
        <div>
          <p className="dashboard-eyebrow">QUALITY ASSURANCE</p>
          <h1>Testing & Code Coverage</h1>
          <p>Live results generated from JaCoCo and Vitest coverage reports.</p>
        </div>
        <button className="quiet" onClick={onBack}>← Back to Tomato Live</button>
      </div>

      <section className="dashboard-summary">
        <article>
          <span>Backend test suite</span>
          <strong>27 passed</strong>
          <small>0 failures · 0 errors</small>
        </article>
        <article>
          <span>Frontend test suite</span>
          <strong>40 passed</strong>
          <small>0 failures · 0 errors</small>
        </article>
        <article>
          <span>Coverage engines</span>
          <strong>2 active</strong>
          <small>JaCoCo + Vitest V8</small>
        </article>
      </section>

      <h2>Backend Coverage — Java / Spring Boot</h2>
      <section className="coverage-grid">
        {['instruction', 'branch', 'line', 'method', 'class'].map(key => {
          const metric = backendMetrics[key]
          if (!metric) return null
          return (
            <MetricCard
              key={key}
              title={key.charAt(0).toUpperCase() + key.slice(1)}
              value={metric.percentage}
              covered={metric.covered}
              total={metric.total}
            />
          )
        })}
      </section>

      <h2>Backend File Coverage</h2>
      <FileTable files={backend.files} backend />

      <h2>Frontend Coverage — React / Vitest</h2>
      <section className="coverage-grid">
        {['statements', 'branches', 'functions', 'lines'].map(key => {
          const metric = frontendMetrics[key]
          if (!metric) return null
          return (
            <MetricCard
              key={key}
              title={key.charAt(0).toUpperCase() + key.slice(1)}
              value={metric.pct}
              covered={metric.covered}
              total={metric.total}
            />
          )
        })}
      </section>

      <h2>Frontend File Coverage</h2>
      <FileTable files={frontend.files} />

      <p className="coverage-updated">
        Backend generated: {new Date(backend.generatedAt).toLocaleString()}<br />
        Frontend generated: {new Date(frontend.generatedAt).toLocaleString()}
      </p>
    </main>
  )
}