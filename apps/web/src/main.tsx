import React from 'react';
import { createRoot } from 'react-dom/client';
import './style.css';

function App() {
  return (
    <main>
      <h1>ViFarm</h1>
      <p>Nền Web React/TypeScript đã sẵn sàng. Giao diện MVP sẽ được dựng theo Figma.</p>
    </main>
  );
}

createRoot(document.getElementById('root')!).render(
  <React.StrictMode><App /></React.StrictMode>
);
