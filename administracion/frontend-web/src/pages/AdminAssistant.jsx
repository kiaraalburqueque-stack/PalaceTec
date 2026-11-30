import { useState } from 'react';
import { askAssistant } from '../services/adminService';

const SUGGESTIONS = ['¿Cómo van las ganancias de hoy?', '¿Qué juegos son los más jugados?', '¿Hay jugadores con alerta de riesgo?', '¿Cuántos jugadores nuevos hay esta semana?'];

// Asistente de reportes: el admin pregunta en lenguaje natural y Gemini responde con los números del panel.
export default function AdminAssistant() {
  const [messages, setMessages] = useState([]);
  const [text, setText] = useState('');
  const [error, setError] = useState('');
  const [sending, setSending] = useState(false);
  async function send(message) {
    const clean = message.trim();
    if (clean.length < 2 || sending) return;
    const history = messages.map(({ role, text: body }) => ({ role, text: body }));
    setMessages((old) => [...old, { role: 'user', text: clean }]);
    setText(''); setError(''); setSending(true);
    try {
      const data = await askAssistant(clean, history);
      setMessages((old) => [...old, { role: 'assistant', text: data.reply, source: data.source }]);
    } catch (err) { setError(err.message); }
    finally { setSending(false); }
  }
  return <section className="page">
    <header className="page-header"><div><h1>Asistente de reportes</h1>
      <p>Pregunta por ganancias, juegos, usuarios o juego responsable. Responde con los datos actuales del panel.</p></div></header>
    <div className="card assistant-card">
      <div className="assistant-log" aria-live="polite">
        {!messages.length && <div className="assistant-suggestions">{SUGGESTIONS.map((item) =>
          <button type="button" className="secondary" key={item} onClick={() => send(item)}>{item}</button>)}</div>}
        {messages.map((item, index) => <p key={index} className={`assistant-msg ${item.role}`}>
          {item.text}{item.source === 'resumen' && <small className="muted"> · resumen automático (sin IA)</small>}</p>)}
        {sending && <p className="assistant-msg assistant muted">Revisando los reportes...</p>}
      </div>
      {error && <p role="alert">{error}</p>}
      <form className="assistant-form" onSubmit={(event) => { event.preventDefault(); send(text); }}>
        <label htmlFor="assistant-text" className="sr-only">Pregunta</label>
        <input id="assistant-text" value={text} maxLength={500} placeholder="Escribe tu pregunta" onChange={(e) => setText(e.target.value)} />
        <button className="primary" disabled={sending || text.trim().length < 2}>Preguntar</button>
      </form>
    </div>
  </section>;
}
