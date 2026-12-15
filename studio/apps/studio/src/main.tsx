import { createRoot } from 'react-dom/client'
import { App } from './App.tsx'
import { studio } from './studio.ts'
import './style.css'

createRoot(document.getElementById('root')!).render(<App />)
void studio.begin()
