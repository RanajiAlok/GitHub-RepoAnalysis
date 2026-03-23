import { Tag } from './Tag'

export function OverviewPanel({ data }) {
    const meta = [
        { label: 'Language',     value: data.primary_language, color: 'blue'   },
        { label: 'Framework',    value: data.framework,        color: 'purple' },
        { label: 'Architecture', value: data.architecture,     color: 'teal'   },
        { label: 'Type',         value: data.project_type,     color: 'amber'  },
    ]
    return (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div className="card">
                <div className="label">Summary</div>
                <p style={{ margin: 0, fontSize: 14, lineHeight: 1.7, color: '#333' }}>{data.summary}</p>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
                {meta.map(({ label, value, color }) => (
                    <div className="card" key={label} style={{ padding: '14px 16px' }}>
                        <div className="label">{label}</div>
                        <Tag color={color}>{value}</Tag>
                    </div>
                ))}
            </div>
            {data.key_features?.length > 0 && (
                <div className="card">
                    <div className="label">Key features</div>
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 7 }}>
                        {data.key_features.map((f, i) => <Tag key={i} color="gray">{f}</Tag>)}
                    </div>
                </div>
            )}
        </div>
    )
}