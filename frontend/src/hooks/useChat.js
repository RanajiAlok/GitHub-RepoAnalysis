import { useState } from 'react'
import { sendChatMessage } from '../api/chatAssistant'

export function useChat(repoContext) {
    const [messages, setMessages] = useState([])
    const [loading, setLoading]   = useState(false)

    const send = async (userText) => {
        const userMsg = { role: 'user', content: userText }
        const updated = [...messages, userMsg]
        setMessages(updated)
        setLoading(true)
        try {
            const reply = await sendChatMessage(updated, repoContext)
            setMessages(m => [...m, { role: 'assistant', content: reply }])
        } catch (e) {
            setMessages(m => [...m, { role: 'assistant', content: 'Error: ' + e.message }])
        }
        setLoading(false)
    }

    return { messages, loading, send }
}