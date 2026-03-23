import { Tag } from './Tag'

const CAT_COLOR = { core: 'blue', testing: 'green', devtools: 'amber', ui: 'purple' }

export function DepsPanel({ data }) {
    const entries = Object.entries(data.by_category || {}).filter(([, v]) => v?.length > 0)
    if (!entries.length) return <div className="card"><div style={{ color: '#aaa', fontSize: 13 }}>No dependencies found.</div></div>
    return (
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
            {entries.map(([cat, deps]) => (
                <div className="card" key={cat}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 12 }}>
                        <Tag color={CAT_COLOR[cat] || 'gray'}>{cat}</Tag>
                        <span style={{ fontSize: 11, color: '#bbb' }}>{deps.length} packages</span>
                    </div>
                    {deps.map((d, i) => (
                        <div key={i} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '5px 0', borderBottom: i < deps.length - 1 ? '0.5px solid #f5f3ee' : 'none' }}>
                            <span style={{ fontFamily: 'monospace', fontSize: 12, color: '#333' }}>{d.name}</span>
                            <span style={{ fontSize: 11, color: '#bbb', fontFamily: 'monospace' }}>{d.version}</span>
                        </div>
                    ))}
                </div>
            ))}
        </div>
    )
}