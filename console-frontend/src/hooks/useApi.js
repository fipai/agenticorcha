import { useCallback, useEffect, useState } from 'react'
import { api } from '../services/api'

/**
 * Phase P2-A.4 — shared `useApi` hook for GET endpoints.
 *
 * Returns `{ data, loading, error, reload, setData }`. The hook is racing-safe:
 * if the component unmounts (or `path` / `version` changes) before the fetch
 * settles, the `setState` calls are guarded by a `cancelled` flag.
 *
 *   const { data, loading, error, reload } = useApi('/api/v1/agents')
 *
 *   // 手动改 path / 加额外 dep: 传第 2 个数组
 *   const { data } = useApi(`/api/v1/skills/${id}`, [id])
 *
 *   // 乐观更新:用 setData
 *   const { data, setData } = useApi('/api/v1/agents')
 *   await api.del(`/api/v1/agents/${id}`)
 *   setData(data.filter(x => x.id !== id))
 *
 * Scope: GET only. For mutations (POST/PUT/DELETE) use the raw `api.*` directly
 * — this hook deliberately avoids caching / queue / react-query-style behavior
 * to keep the mental model flat.
 */
export function useApi(path, deps = []) {
  // 数据默认空对象 — 让 data.items / data.total 等访问在 fetch 完成前不会 throw。
  // (P2-A.5 期间发现 AgentsList 等页在 initial render 时访问 .items 触发 null deref)
  const [data, setData] = useState({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [version, setVersion] = useState(0)
  const reload = useCallback(() => setVersion((v) => v + 1), [])

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setError('')
    api
      .get(path)
      .then((d) => {
        if (!cancelled) setData(d)
      })
      .catch((e) => {
        if (!cancelled) setError(String(e.message || e))
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [path, version, ...deps])

  return { data, loading, error, reload, setData }
}
