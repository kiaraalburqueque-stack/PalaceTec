import { it, expect, vi, afterEach } from 'vitest';
import { render, screen, cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import '@testing-library/jest-dom/vitest';
import AdminAssistant from './AdminAssistant';
import { askAssistant } from '../services/adminService';
vi.mock('../services/adminService', () => ({ askAssistant: vi.fn() }));
afterEach(() => { cleanup(); vi.clearAllMocks(); });
it('envía la pregunta con el historial y muestra la respuesta', async () => {
  askAssistant.mockResolvedValueOnce({ reply: 'Hoy el margen es 120.00 CRD.', source: 'gemini' })
    .mockResolvedValueOnce({ reply: 'Ruleta Europea lidera.', source: 'resumen' });
  const user = userEvent.setup();
  render(<AdminAssistant />);
  await user.click(screen.getByRole('button', { name: '¿Cómo van las ganancias de hoy?' }));
  expect(await screen.findByText('Hoy el margen es 120.00 CRD.')).toBeInTheDocument();
  await user.type(screen.getByLabelText('Pregunta'), 'y los juegos?');
  await user.click(screen.getByRole('button', { name: 'Preguntar' }));
  expect(await screen.findByText('Ruleta Europea lidera.')).toBeInTheDocument();
  expect(screen.getByText(/resumen automático/)).toBeInTheDocument();
  expect(askAssistant).toHaveBeenLastCalledWith('y los juegos?', [
    { role: 'user', text: '¿Cómo van las ganancias de hoy?' }, { role: 'assistant', text: 'Hoy el margen es 120.00 CRD.' }]);
});
it('muestra el error del servidor', async () => {
  askAssistant.mockRejectedValue(new Error('Demasiadas preguntas, espera un momento.'));
  const user = userEvent.setup();
  render(<AdminAssistant />);
  await user.type(screen.getByLabelText('Pregunta'), 'hola');
  await user.click(screen.getByRole('button', { name: 'Preguntar' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('Demasiadas preguntas');
});
