import { api } from './api'

export const taskApi = {
  list: async () => {
    const result = await api.get('/api/v1/tasks?page=1&pageSize=50')
    return Array.isArray(result) ? result : (result.items || [])
  },
  get: (id) => api.get(`/api/v1/tasks/${id}`),
  create: (payload) => api.post('/api/v1/tasks', payload),
  runs: (id) => api.get(`/api/v1/tasks/${id}/runs`),
  run: (id) => api.post(`/api/v1/tasks/${id}/runs`),
  runDetail: (id, runId) => api.get(`/api/v1/tasks/${id}/runs/${runId}`),
  retry: (id, runId) => api.post(`/api/v1/tasks/${id}/runs/${runId}/retry`),
  cancel: (id, runId) => api.post(`/api/v1/tasks/${id}/runs/${runId}/cancel`),
  approveReview: (id, runId) => api.post(`/api/v1/tasks/${id}/runs/${runId}/review/approve`),
  rejectReview: (id, runId, reason) => api.post(`/api/v1/tasks/${id}/runs/${runId}/review/reject`, { reason }),
}
