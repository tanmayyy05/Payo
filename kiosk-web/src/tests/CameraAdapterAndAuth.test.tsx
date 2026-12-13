import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { captureFrameSequence, FakeCameraAdapter, WebRtcCameraAdapter } from '../features/camera/CameraAdapter';
import { AuthPage } from '../pages/AuthPage';
import { formatMoney } from '../types/payo';

describe('Payo Kiosk Web Phase 1-3 Unit Tests', () => {
  it('FakeCameraAdapter handles ready, fault simulation, and recovery states', async () => {
    const adapter = new FakeCameraAdapter();
    const ready = await adapter.init();
    expect(ready.state).toBe('READY');

    const frame = await adapter.captureTestFrame();
    expect(frame.simulated).toBe(true);
    await expect(captureFrameSequence(adapter, 2, 0)).resolves.toEqual([
      'SIM_FRAME:SANDBOX_DEMO:FRAME1',
      'SIM_FRAME:SANDBOX_DEMO:FRAME1'
    ]);

    const denied = adapter.simulateFault('PERMISSION_DENIED');
    expect(denied.state).toBe('PERMISSION_DENIED');
    await expect(adapter.captureTestFrame()).rejects.toThrow(/Camera unavailable/);

    const recovered = await adapter.init();
    expect(recovered.state).toBe('READY');
  });

  it('WebRtcCameraAdapter degrades safely when MediaDevices is unavailable', async () => {
    const adapter = new WebRtcCameraAdapter();
    const status = await adapter.init(null);
    expect(status.state).toBe('UNPLUGGED');
    await expect(adapter.captureTestFrame()).rejects.toThrow(/Webcam unavailable/);
  });

  it('formats minor INR paise values accurately without floating drift', () => {
    expect(formatMoney(18000, 'INR')).toContain('180.00');
  });

  it('renders AuthPage with sandbox warning and demo account selectors', () => {
    render(<AuthPage onAuthenticated={() => {}} />);
    expect(screen.getByText(/SANDBOX MVP/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Merchant Demo/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Customer Demo/i })).toBeInTheDocument();
  });
});
