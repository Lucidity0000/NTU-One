import { createRoot } from 'react-dom/client'
import '@fontsource-variable/dm-sans'
import './styles.css'
import App from './App'
import { android } from './lib/android'
import { StudentProvider } from './state'

createRoot(document.getElementById('root')!).render(
  <StudentProvider>
    <App />
  </StudentProvider>,
)

if (import.meta.env.PROD && !android && !window.__coolAssets && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => {})
  })
}
