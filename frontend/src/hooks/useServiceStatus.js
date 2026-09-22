import { useState, useEffect } from 'react'
import { checkAllHealth } from '../services/api'

/**
 * 服务状态 Hook
 * @returns {{ unified: boolean, agent: boolean, directllm: boolean, checking: boolean }}
 */
export function useServiceStatus() {
  const [status, setStatus] = useState({
    unified: false,
    agent: false,
    directllm: false,
    checking: true,
  })

  const check = async () => {
    setStatus((prev) => ({ ...prev, checking: true }))
    const result = await checkAllHealth()
    setStatus({ ...result, checking: false })
  }

  useEffect(() => {
    check()
    // 每 30 秒检查一次
    const interval = setInterval(check, 30000)
    return () => clearInterval(interval)
  }, [])

  return { ...status, refetch: check }
}
