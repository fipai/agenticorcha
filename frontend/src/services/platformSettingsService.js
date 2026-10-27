import { request } from './capabilityService'

export function listPlatformSettings(category) {
  return request(`/api/v1/platform/settings?category=${encodeURIComponent(category)}`)
}

export function savePlatformSettings(category, items) {
  return request(`/api/v1/platform/settings?category=${encodeURIComponent(category)}`, {
    method: 'PUT',
    body: JSON.stringify({
      items: items.map(({ id, name, description, icon, ...item }) => ({ key: id, ...item })),
    }),
  })
}
