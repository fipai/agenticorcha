/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_UNIFIED_URL: string
  readonly VITE_AGENT_URL: string
  readonly VITE_DIRECTLLM_URL: string
  readonly VITE_USE_MOCK: string
  readonly VITE_APP_TITLE: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
