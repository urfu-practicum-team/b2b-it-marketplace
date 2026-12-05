import { useEffect, useState } from 'react'

export default function useOrderResource(path, token, attempt = 0) {
  const [result, setResult] = useState(null)
  useEffect(() => {
    if (!token || !path) {
      return
    }
    const controller = new AbortController()
    async function load() {
      try {
        const response = await fetch('/api/v1' + path, { headers: { Authorization: 'Bearer ' + token }, signal: controller.signal })
        if (!response.ok) {
          throw new Error(String(response.status))
        }
        const data = await response.json()
        if (!controller.signal.aborted) {
          setResult({ path, attempt, data })
        }
      } catch (error) {
        if (!controller.signal.aborted) {
          setResult({ path, attempt, error: error.message })
        }
      }
    }
    load()
    return () => controller.abort()
  }, [path, token, attempt])
  return result?.path === path && result.attempt === attempt ? result : null
}
