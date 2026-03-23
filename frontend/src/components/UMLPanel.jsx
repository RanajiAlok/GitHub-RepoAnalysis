import { useState } from 'react'
import { Tag } from './Tag'

export function UMLPanel({ data }) {
    const [tab, setTab] = useState('classes')
    const tabs = [
        { id: 'classes',    label: 'Classes'    },
        { id: 'sequence',   label: 'Sequence'   },
        { id: 'components', label: 'Components' },
    ]

    return (
        <div>
            <div style={{ display: 'flex', gap: 6, marginBottom: 16 }}>
                {tabs.map(t => (
                    <button key={t.id} onClick={() => setTab(t.id)} className={`tab-btn ${tab === t.id ? 'active' : ''}`}>
                        {t.label}
                    </button>
                ))}
            </div>

            {tab === 'classes' && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
                    {data.classes?.map((cls, i) => (
                        <div className="card" key={i}>
                            <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 12, paddingBottom: 10, borderBottom: '0.5px solid #f0ede6' }}>
                                <span style={{ fontSize: 14, fontWeight: 600, color: '#1a1a2e' }}>{cls.name}</span>
                                <Tag color={cls.type === 'interface' ? 'teal' : cls.type === 'abstract' ? 'amber' : 'blue'}>{cls.type}</Tag>
                                {cls.extends && <span style={{ fontSize: 12, color: '#aaa' }}>extends <span style={{ color: '#534AB7' }}>{cls.extends}</span></span>}
                            </div>
                            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 16 }}>
                                {cls.attributes?.length > 0 && (
                                    <div>
                                        <div className="mono-label">ATTRIBUTES</div>
                                        {cls.attributes.map((a, j) => (
                                            <div key={j} style={{ fontFamily: 'monospace', fontSize: 12, color: '#555', padding: '2px 0' }}>
                                                <span style={{ color: '#854F0B' }}>{a.access} </span>
                                                <span style={{ color: '#333' }}>{a.name}</span>
                                                <span style={{ color: '#aaa' }}>: </span>
                                                <span style={{ color: '#185FA5' }}>{a.type}</span>
                                            </div>
                                        ))}
                                    </div>
                                )}
                                {cls.methods?.length > 0 && (
                                    <div>
                                        <div className="mono-label">METHODS</div>
                                        {cls.methods.map((m, j) => (
                                            <div key={j} style={{ fontFamily: 'monospace', fontSize: 12, color: '#555', padding: '2px 0' }}>
                                                <span style={{ color: '#854F0B' }}>{m.access} </span>
                                                <span style={{ color: '#0f6e56' }}>{m.name}</span>
                                                <span style={{ color: '#aaa' }}>({m.params}): </span>
                                                <span style={{ color: '#185FA5' }}>{m.return_type}</span>
                                            </div>
                                        ))}
                                    </div>
                                )}
                            </div>
                        </div>
                    ))}
                </div>
            )}

            {tab === 'sequence' && (
                <div className="card">
                    <div className="label">Request / response flow</div>
                    {data.sequence_diagram?.split('\n').map((line, i, arr) => {
                        const isReturn = line.includes('-->')
                        const [from, rest] = line.split(isReturn ? '-->' : '->').map(s => s.trim())
                        const colonIdx = (rest || '').indexOf(':')
                        const to = rest?.substring(0, colonIdx).trim()
                        const action = rest?.substring(colonIdx + 1).trim()
                        return (
                            <div key={i} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '8px 0', borderBottom: i < arr.length - 1 ? '0.5px solid #f5f3ee' : 'none' }}>
                                <span style={{ fontSize: 12, fontWeight: 500, color: '#1a1a2e', minWidth: 90, textAlign: 'right' }}>{from}</span>
                                <div style={{ flex: 1, display: 'flex', alignItems: 'center', gap: 6 }}>
                                    <div style={{ flex: 1, height: 1, background: isReturn ? '#5DCAA5' : '#7F77DD' }} />
                                    <span style={{ fontSize: 11, color: isReturn ? '#0f6e56' : '#534AB7', whiteSpace: 'nowrap' }}>{isReturn ? '◄' : '►'} {action}</span>
                                    <div style={{ flex: 1, height: 1, background: isReturn ? '#5DCAA5' : '#7F77DD' }} />
                                </div>
                                <span style={{ fontSize: 12, fontWeight: 500, color: '#1a1a2e', minWidth: 90 }}>{to}</span>
                            </div>
                        )
                    })}
                </div>
            )}

            {tab === 'components' && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                    {data.components?.map((c, i) => (
                        <div key={i} className="card" style={{ borderLeft: `3px solid ${['#7F77DD','#1D9E75','#378ADD'][i % 3]}`, borderRadius: '0 14px 14px 0', paddingLeft: 18 }}>
                            <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 6 }}>
                                <span style={{ fontSize: 14, fontWeight: 600, color: '#1a1a2e' }}>{c.name}</span>
                                <Tag color={c.layer === 'business' ? 'purple' : c.layer === 'presentation' ? 'teal' : 'amber'}>{c.layer}</Tag>
                            </div>
                            <p style={{ margin: '0 0 8px', fontSize: 13, color: '#666', lineHeight: 1.5 }}>{c.description}</p>
                            <div style={{ display: 'flex', gap: 5, flexWrap: 'wrap' }}>
                                {c.dependencies?.map((d, j) => <Tag key={j} color="gray">{d}</Tag>)}
                            </div>
                        </div>
                    ))}
                </div>
            )}
        </div>
    )
}