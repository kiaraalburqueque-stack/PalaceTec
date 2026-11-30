import { it, expect, vi, afterEach } from 'vitest';
import { render, screen, cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import '@testing-library/jest-dom/vitest';
import Promotions from './Promotions';
import { sendPromotion } from '../services/adminService';
vi.mock('../services/adminService', () => ({ sendPromotion: vi.fn() }));
afterEach(() => { cleanup(); vi.clearAllMocks(); });
it('envía la promoción con su fecha de vencimiento', async () => {
  sendPromotion.mockResolvedValue({ sent: 3, skipped: 1 });
  const user = userEvent.setup();
  render(<Promotions />);
  await user.type(screen.getByLabelText('Título'), 'Bono de diciembre');
  await user.type(screen.getByLabelText('Mensaje'), 'Créditos extra todo el mes');
  await user.type(screen.getByLabelText('Válida hasta (opcional)'), '2099-12-31');
  await user.click(screen.getByRole('button', { name: 'Enviar promoción' }));
  expect(sendPromotion).toHaveBeenCalledWith({ title: 'Bono de diciembre', message: 'Créditos extra todo el mes', send_email: false, valid_until: '2099-12-31' });
  expect(await screen.findByRole('status')).toHaveTextContent('Se verá hasta el 31/12/2099');
});
it('sin fecha la promoción no vence', async () => {
  sendPromotion.mockResolvedValue({ sent: 3, skipped: 0 });
  const user = userEvent.setup();
  render(<Promotions />);
  await user.type(screen.getByLabelText('Título'), 'Bienvenida');
  await user.type(screen.getByLabelText('Mensaje'), 'Gracias por jugar');
  await user.click(screen.getByRole('button', { name: 'Enviar promoción' }));
  expect(sendPromotion).toHaveBeenCalledWith(expect.objectContaining({ valid_until: null }));
});
