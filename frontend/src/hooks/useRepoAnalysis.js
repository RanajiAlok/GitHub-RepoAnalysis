import { useState } from 'react'
import { analyseRepo } from '../api/analyseRepo'

export function useRepoAnalysis() {
    const [result, setResult]   = useState(null)
    const [loading, setLoading] = useState(false)
    const [error, setError]     = useState('')

    const analyse = async (url) => {
        setLoading(true)
        setError('')
        setResult(null)
        try {
            const data = await analyseRepo(url)
            setResult(data)
        } catch (e) {
            setError(e.message)
        }
        setLoading(false)
    }

    return { result, loading, error, analyse }
}