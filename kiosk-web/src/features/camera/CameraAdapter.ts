export type CameraHealthState =
  | 'IDLE'
  | 'READY'
  | 'CAPTURING'
  | 'PERMISSION_DENIED'
  | 'UNPLUGGED'
  | 'BUSY'
  | 'ERROR';

export interface CameraStatusSnapshot {
  state: CameraHealthState;
  adapterName: string;
  message: string;
  lastFrameCapturedAt?: string;
}

/**
 * Replaceable camera boundary so laptop webcam (Phase 3 getUserMedia),
 * custom USB kiosk cameras, and test doubles share a single contract.
 */
export interface CameraAdapter {
  readonly name: string;
  init(): Promise<CameraStatusSnapshot>;
  captureTestFrame(): Promise<{ capturedAt: string; simulated: boolean }>;
  stop(): Promise<CameraStatusSnapshot>;
  simulateFault?(fault: 'PERMISSION_DENIED' | 'UNPLUGGED' | 'BUSY'): CameraStatusSnapshot;
}

export class FakeCameraAdapter implements CameraAdapter {
  readonly name = 'FakeCameraAdapter (Phase 1 Sandbox)';
  private state: CameraHealthState = 'IDLE';

  async init(): Promise<CameraStatusSnapshot> {
    this.state = 'READY';
    return {
      state: this.state,
      adapterName: this.name,
      message: 'Simulated camera ready. Face capture is disabled until Phase 3 consent & liveness rules are active; use non-face approval fallback.'
    };
  }

  async captureTestFrame(): Promise<{ capturedAt: string; simulated: boolean }> {
    if (this.state !== 'READY') {
      throw new Error(`Camera unavailable in state ${this.state}. Recover camera or use non-face fallback.`);
    }
    return {
      capturedAt: new Date().toISOString(),
      simulated: true
    };
  }

  async stop(): Promise<CameraStatusSnapshot> {
    this.state = 'IDLE';
    return {
      state: this.state,
      adapterName: this.name,
      message: 'Camera stream stopped safely.'
    };
  }

  simulateFault(fault: 'PERMISSION_DENIED' | 'UNPLUGGED' | 'BUSY'): CameraStatusSnapshot {
    this.state = fault;
    const messages: Record<typeof fault, string> = {
      PERMISSION_DENIED: 'Camera permission denied by browser/OS. Grant permission or use non-face fallback.',
      UNPLUGGED: 'Camera device disconnected. Reconnect USB/webcam and retry, or use non-face fallback.',
      BUSY: 'Camera is currently in use by another application. Close other apps or use non-face fallback.'
    };
    return {
      state: this.state,
      adapterName: this.name,
      message: messages[fault]
    };
  }
}
