import { useEffect, useState } from 'react'

const amountPattern = /^\d{1,12}(\.\d{1,2})?$/

export default function useCommissionPreview(amount, token, delay = 0) {
  const value = amount === null || amount === undefined ? '' : String(amount).trim().replace(',', '.')
  const valid = amountPattern.test(value) && Number(value) > 0
  const [result, setResult] = useState(null)

  useEffect(() => {
    if (!valid || !token) {
      return
    }
    const controller = new AbortController()
    const timer = setTimeout(async () => {
      try {
        const response = await fetch('/api/v1/commission/preview?amount=' + encodeURIComponent(value),
          { headers: { Authorization: 'Bearer ' + token }, signal: controller.signal })
        const body = response.ok ? await response.json() : null
        const data = typeof body?.commissionAmount === 'number' && typeof body?.executorPayout === 'number' ? body : null
        if (!controller.signal.aborted) {
          setResult({ value, data })
        }
      } catch {
        if (!controller.signal.aborted) {
          setResult({ value, data: null })
        }
      }
    }, delay)
    return () => {
      clearTimeout(timer)
      controller.abort()
    }
  }, [value, valid, token, delay])

  return valid && result?.value === value ? result.data : null
}
