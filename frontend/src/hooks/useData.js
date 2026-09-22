import { useState, useEffect, useCallback } from 'react'
import {
  fetchAgentList,
  fetchSkillList,
  fetchKnowledgeBase,
  fetchDatasets,
  fetchMetrics,
  fetchSessionList,
  fetchArtifactList,
  fetchTaskList,
  fetchNotificationList,
  fetchCurrentUser,
} from '../services/apiService'

/**
 * 通用数据获取 Hook
 */
function useData(fetchFn, deps = []) {
  const [data, setData] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)

  const load = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const result = await fetchFn()
      setData(result)
    } catch (e) {
      console.warn('Fetch failed:', e)
      setError(e)
      setData(null)
    } finally {
      setLoading(false)
    }
  }, deps)

  useEffect(() => {
    load()
  }, [load])

  return { data, loading, error, refetch: load }
}

/**
 * 智能体列表
 */
export function useAgents() {
  return useData(fetchAgentList, [])
}

/**
 * 技能列表
 */
export function useSkills() {
  return useData(fetchSkillList, [])
}

/**
 * 知识库
 */
export function useKnowledgeBase() {
  return useData(fetchKnowledgeBase, [])
}

/**
 * 数据集
 */
export function useDatasets() {
  return useData(fetchDatasets, [])
}

/**
 * 指标库
 */
export function useMetrics() {
  return useData(fetchMetrics, [])
}

/**
 * 资源列表（按类型）
 */
export function useResources(type = 'kb') {
  const fetchFn = useCallback(() => {
    switch (type) {
      case 'kb': return fetchKnowledgeBase()
      case 'ds': return fetchDatasets()
      case 'metric': return fetchMetrics()
      default: return fetchKnowledgeBase()
    }
  }, [type])

  return useData(fetchFn, [type])
}

/**
 * 历史会话
 */
export function useSessions() {
  return useData(fetchSessionList, [])
}

/**
 * 产出物
 */
export function useArtifacts() {
  return useData(fetchArtifactList, [])
}

/**
 * 任务列表
 */
export function useTasks() {
  return useData(fetchTaskList, [])
}

/**
 * 通知列表
 */
export function useNotifications() {
  return useData(fetchNotificationList, [])
}

/**
 * 当前用户
 */
export function useCurrentUser() {
  return useData(fetchCurrentUser, [])
}
