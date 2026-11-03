import { request } from './capabilityService'
import { CONTROL_API } from './backend.js'

export function listPlatformSettings(category) {
  return request(`${CONTROL_API}/platform/settings?category=${encodeURIComponent(category)}`)
}

export function savePlatformSettings(category, items) {
  return request(`${CONTROL_API}/platform/settings?category=${encodeURIComponent(category)}`, {
    method: 'PUT',
    body: JSON.stringify({
      items: items.map(({ id, name, description, icon, ...item }) => ({ key: id, ...item })),
    }),
  })
}
