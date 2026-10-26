import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App.jsx'
import { migrateLocalStorage } from './utils/migrateLocalStorage.js'
import '@fortawesome/fontawesome-free/css/all.min.css'
import './index.css'

migrateLocalStorage(console)

ReactDOM.createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
)
