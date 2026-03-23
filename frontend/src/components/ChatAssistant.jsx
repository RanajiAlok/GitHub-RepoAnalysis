import { useState, useRef, useEffect } from 'react'
import { useChat } from '../hooks/useChat'

const SUGGESTIONS = [
    'What design patterns are used?',
    'How does routing work?',
    'Any security concerns?',
    'How to add middleware?',
]

export function ChatAssistant({ repoContext }) {
    const { messages, loading, send } = useChat(repoContext)
    const [input, setInput] = useState('')
    const bottomRef = useRef(null)

    const allMsgs = [
        { role: 'assistant', content: 'Hi! I have full context of this repository. Ask me anything — architecture, patterns, improvements, or specific files.' },
        ...messages,
    ]

    useEffect(() => { bottomRef.current?.scrollIntoView({ behavior: 'smooth' }) }, [messages])

    const handleSend = (text) => {
        const q = (text || input).trim()
        if (!q || loading) return
        setInput('')
        send(q)
    }

    return (
        <div style={{ display: 'flex', flexDirection: 'column', height: 520 }}>
            <div style={{ flex: 1, overflowY: 'auto', paddingBottom: 12 }}>
                {allMsgs.map((m, i) => (
                    <div key={i} style={{ marginBottom: 14, display: 'flex', flexDirection: 'column', alignItems: m.role === 'user' ? 'flex-end' : 'flex-start' }}>
                        <div style={{ fontSize: 11, color: '#bbb', marginBottom: 3, padding: '0 4px' }}>
                            {m.role === 'user' ? 'You' : 'Repo assistant'}
                        </div>
                        <div style={{
                            maxWidth: '85%', padding: '10px 14px', borderRadius: 14, fontSize: 13,
                            lineHeight: 1.6, whiteSpace: 'pre-wrap',
                            background: m.role === 'user' ? '#1a1a2e' : '#f8f7f4',
                            color: m.role === 'user' ? '#e8e6ff' : '#333',
                            borderBottomRightRadius: m.role === 'user' ? 4 : 14,
                            borderBottomLeftRadius: m.role === 'assistant' ? 4 : 14,
                            border: m.role === 'assistant' ? '0.5px solid #ede9e0' : 'none',
                        }}>{m.content}</div>
                    </div>
                ))}
                {loading && (
                    <div style={{ display: 'flex', alignItems: 'flex-start' }}>
                        <div style={{ padding: '12px 16px', borderRadius: 14, borderBottomLeftRadius: 4, background: '#f8f7f4', border: '0.5px solid #ede9e0', display: 'flex', gap: 5 }}>
                            {[0,1,2].map(i => (
                                <div key={i} style={{ width: 6, height: 6, borderRadius: '50%', background: '#ccc', animation: 'bounce 1s infinite', animationDelay: `${i*0.2}s` }} />
                            ))}
                        </div>
                    </div>
                )}
                <div ref={bottomRef} />
            </div>

            <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginBottom: 10 }}>
                {SUGGESTIONS.map(s => (
                    <button key={s} onClick={() => handleSend(s)} style={{ fontSize: 11, padding: '4px 10px', borderRadius: 20, border: '0.5px solid #ddd', background: 'transparent', color: '#777', cursor: 'pointer' }}>{s}</button>
                ))}
            </div>

            <div style={{ display: 'flex', gap: 8 }}>
                <input value={input} onChange={e => setInput(e.target.value)} onKeyDown={e => e.key === 'Enter' && handleSend()}
                       placeholder="Ask anything about this codebase…"
                       style={{ flex: 1, fontSize: 13, padding: '10px 14px', borderRadius: 10, border: '0.5px solid #ddd', outline: 'none', background: '#faf9f7', color: '#333' }} />
                <button onClick={() => handleSend()} disabled={!input.trim() || loading} style={{
                    padding: '10px 20px', borderRadius: 10, fontSize: 13, fontWeight: 500, border: 'none', cursor: 'pointer',
                    background: input.trim() && !loading ? '#1a1a2e' : '#eee',
                    color: input.trim() && !loading ? '#fff' : '#aaa', transition: 'all .15s',
                }}>Send</button>
            </div>
        </div>
    )
}