import { useState } from 'react'
import { useRepoAnalysis } from './hooks/useRepoAnalysis'
import { OverviewPanel }  from './components/OverviewPanel'
import { UMLPanel }       from './components/UMLPanel'
import { DatabasePanel }  from './components/DatabasePanel'
import { DepsPanel }      from './components/DepsPanel'
import { ChatAssistant }  from './components/ChatAssistant'
import './index.css'

const TABS = [
  { id: 'overview', label: 'Overview',     icon: '◈' },
  { id: 'uml',      label: 'UML',          icon: '⬡' },
  { id: 'db',       label: 'Database',     icon: '◫' },
  { id: 'deps',     label: 'Dependencies', icon: '⬡' },
  { id: 'chat',     label: 'AI Assistant', icon: '✦' },
]

const EXAMPLES = ['facebook/react', 'expressjs/express', 'fastapi/fastapi', 'vercel/next.js']

export default function App() {
  const [url, setUrl]           = useState('')
  const [activeTab, setActiveTab] = useState('overview')
  const { result, loading, error, analyse } = useRepoAnalysis()

  const handleAnalyse = () => {
    if (!url.trim()) return
    if (!/github\.com\/[\w.\-]+\/[\w.\-]+/.test(url)) return
    analyse(url)
    setActiveTab('overview')
  }

  return (
      <div className="app">
        {/* Header */}
        <header className="header">
          <div className="logo">G</div>
          <span className="header-title">GitHub Repo Analyser</span>
        </header>

        {/* Hero */}
        <section className="hero">
          <div className="hero-inner">
            <h1>Ask me</h1>
            <p>Analyse any GitHub repository</p>
            <div className="search-row">
              <input value={url} onChange={e => setUrl(e.target.value)}
                     onKeyDown={e => e.key === 'Enter' && handleAnalyse()}
                     placeholder="https://github.com/owner/repository" className="search-input" />
              <button onClick={handleAnalyse} disabled={loading} className="search-btn">
                {loading ? <span className="spinner" /> : null}
                {loading ? 'Analysing' : 'Analyse →'}
              </button>
            </div>
            {error && <div className="error-msg">{error}</div>}
            <div className="examples">
              <span className="examples-label">Get UML diagrams, DB schema, dependencies, and an AI assistant — instantly</span>
            </div>
          </div>
        </section>

        {/* Content */}
        <main className="main">
          {result && (
              <div className="fade-in">
                <div className="repo-pill">
                  <div className="repo-dot" />
                  <span className="repo-url">{url}</span>
                  <span className="repo-badge">Analysed ✓</span>
                </div>
                <div className="tab-bar">
                  {TABS.map(t => (
                      <button key={t.id} onClick={() => setActiveTab(t.id)}
                              className={`tab-item ${activeTab === t.id ? 'active' : ''}`}>
                        <span className="tab-icon">{t.icon}</span>{t.label}
                      </button>
                  ))}
                </div>
                <div className="panel fade-in">
                  {activeTab === 'overview' && <OverviewPanel data={result.overview} />}
                  {activeTab === 'uml'      && <UMLPanel      data={result.uml} />}
                  {activeTab === 'db'       && <DatabasePanel data={result.database} />}
                  {activeTab === 'deps'     && <DepsPanel     data={result.dependencies} />}
                  {activeTab === 'chat'     && <ChatAssistant repoContext={result.repo_context} />}
                </div>
              </div>
          )}

          {!result && !loading && (
              <div className="feature-grid">
                {[
                  { icon: '⬡', title: 'UML diagrams',   desc: 'Classes, sequence flows, component architecture' },
                  { icon: '◫', title: 'DB schema',       desc: 'Tables, columns, types, and relationships'       },
                  { icon: '✦', title: 'AI assistant',    desc: 'Ask anything about the codebase'                 },
                ].map(f => (
                    <div className="feature-card" key={f.title}>
                      <div className="feature-icon">{f.icon}</div>
                      <div className="feature-title">{f.title}</div>
                      <div className="feature-desc">{f.desc}</div>
                    </div>
                ))}
              </div>
          )}
        </main>
      </div>
  )
}