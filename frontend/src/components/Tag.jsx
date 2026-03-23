const COLORS = {
    blue:   { bg: '#E6F1FB', text: '#0C447C' },
    teal:   { bg: '#E1F5EE', text: '#085041' },
    purple: { bg: '#EEEDFE', text: '#3C3489' },
    amber:  { bg: '#FAEEDA', text: '#633806' },
    green:  { bg: '#EAF3DE', text: '#27500A' },
    red:    { bg: '#FCEBEB', text: '#791F1F' },
    gray:   { bg: '#F1EFE8', text: '#444441' },
}

export function Tag({ color = 'gray', children }) {
    const c = COLORS[color] || COLORS.gray
    return (
        <span style={{
            background: c.bg, color: c.text,
            fontSize: 11, fontWeight: 500,
            padding: '2px 9px', borderRadius: 20,
            display: 'inline-block', whiteSpace: 'nowrap',
        }}>
      {children}
    </span>
    )
}