import { useState } from 'react'
import { Tag } from './Tag'

export function DatabasePanel({ data }) {
    const [sel, setSel] = useState(0)

    if (!data.tables?.length) return (
        <div className="card" style={{ textAlign: 'center', padding: 48 }}>
            <div style={{ fontSize: 40, marginBottom: 12 }}>🗄️</div>
            <div style={{ fontSize: 14, color: '#aaa' }}>No database schema detected.</div>
            <div style={{ fontSize: 12, color: '#ccc', marginTop: 4 }}>
                This project uses {data.db_type === 'none' ? 'no database' : data.db_type}
            </div>
        </div>
    )

    return (
        <div style={{ display: 'grid', gridTemplateColumns: '180px 1fr', gap: 14 }}>
            <div>
                {data.tables.map((t, i) => (
                    <div key={i} onClick={() => setSel(i)} style={{
                        padding: '9px 14px', borderRadius: 10, cursor: 'pointer', fontSize: 13, marginBottom: 4,
                        background: sel === i ? '#1a1a2e' : '#f8f7f4',
                        color: sel === i ? '#fff' : '#444', fontWeight: sel === i ? 500 : 400,
                    }}>{t.name}</div>
                ))}
            </div>
            {data.tables[sel] && (
                <div className="card">
                    <div style={{ fontSize: 15, fontWeight: 600, marginBottom: 14, color: '#1a1a2e' }}>{data.tables[sel].name}</div>
                    <table style={{ width: '100%', fontSize: 12, borderCollapse: 'collapse' }}>
                        <thead>
                        <tr style={{ borderBottom: '0.5px solid #eee' }}>
                            {['Column','Type','Constraints','Notes'].map(h => (
                                <th key={h} style={{ textAlign: 'left', padding: '4px 10px', color: '#aaa', fontWeight: 500 }}>{h}</th>
                            ))}
                        </tr>
                        </thead>
                        <tbody>
                        {data.tables[sel].columns?.map((col, i) => (
                            <tr key={i} style={{ background: i % 2 === 0 ? 'transparent' : '#faf9f7' }}>
                                <td style={{ padding: '6px 10px', fontFamily: 'monospace', fontWeight: col.is_pk ? 600 : 400, color: '#1a1a2e' }}>
                                    {col.is_pk && <span style={{ color: '#854F0B', marginRight: 4, fontSize: 10 }}>PK</span>}
                                    {col.is_fk && <span style={{ color: '#185FA5', marginRight: 4, fontSize: 10 }}>FK</span>}
                                    {col.name}
                                </td>
                                <td style={{ padding: '6px 10px', fontFamily: 'monospace', color: '#185FA5' }}>{col.type}</td>
                                <td style={{ padding: '6px 10px' }}>
                                    <div style={{ display: 'flex', gap: 4, flexWrap: 'wrap' }}>
                                        {col.constraints?.map((c, j) => <Tag key={j} color="gray">{c}</Tag>)}
                                    </div>
                                </td>
                                <td style={{ padding: '6px 10px', color: '#999' }}>{col.description}</td>
                            </tr>
                        ))}
                        </tbody>
                    </table>
                </div>
            )}
        </div>
    )
}