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
  init(videoEl?: HTMLVideoElement | null): Promise<CameraStatusSnapshot>;
  captureTestFrame(): Promise<{ capturedAt: string; simulated: boolean; frameDataUrl?: string }>;
  stop(): Promise<CameraStatusSnapshot>;
  simulateFault?(fault: 'PERMISSION_DENIED' | 'UNPLUGGED' | 'BUSY'): CameraStatusSnapshot;
}

export async function captureFrameSequence(
  adapter: CameraAdapter,
  count = 2,
  intervalMs = 1200
): Promise<string[]> {
  const frames: string[] = [];
  for (let i = 0; i < count; i += 1) {
    const frame = await adapter.captureTestFrame();
    if (!frame.frameDataUrl) {
      throw new Error('Camera did not provide an image frame.');
    }
    frames.push(frame.frameDataUrl);
    if (i < count - 1) {
      await new Promise((resolve) => window.setTimeout(resolve, intervalMs));
    }
  }
  return frames;
}

export class FakeCameraAdapter implements CameraAdapter {
  readonly name = 'FakeCameraAdapter (Sandbox)';
  private state: CameraHealthState = 'IDLE';

  async init(): Promise<CameraStatusSnapshot> {
    this.state = 'READY';
    return {
      state: this.state,
      adapterName: this.name,
      message: 'Simulated camera ready. Supports test-frame capture and fault recovery; non-face PIN/app fallback remains available.'
    };
  }

  async captureTestFrame(): Promise<{ capturedAt: string; simulated: boolean; frameDataUrl?: string }> {
    if (this.state !== 'READY') {
      throw new Error(`Camera unavailable in state ${this.state}. Recover camera or use non-face fallback.`);
    }
    return {
      capturedAt: new Date().toISOString(),
      simulated: true,
      frameDataUrl: 'SIM_FRAME:SANDBOX_DEMO:FRAME1'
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

export class WebRtcCameraAdapter implements CameraAdapter {
  readonly name = 'Browser Webcam (getUserMedia)';
  private state: CameraHealthState = 'IDLE';
  private stream: MediaStream | null = null;
  private videoEl: HTMLVideoElement | null = null;

  async init(videoEl?: HTMLVideoElement | null): Promise<CameraStatusSnapshot> {
    if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
      this.state = 'UNPLUGGED';
      return {
        state: this.state,
        adapterName: this.name,
        message: 'MediaDevices.getUserMedia is unavailable in this browser/context. Use HTTPS/localhost or non-face fallback.'
      };
    }

    if (this.stream) {
      await this.stop();
    }

    try {
      this.stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'user', width: { ideal: 640 }, height: { ideal: 480 } },
        audio: false
      });
      this.videoEl = videoEl ?? null;
      if (this.videoEl) {
        this.videoEl.srcObject = this.stream;
        await this.videoEl.play();
        await this.waitForVideoFrame(this.videoEl);
      }
      this.state = 'READY';
      return {
        state: this.state,
        adapterName: this.name,
        message: 'Live webcam preview active. Captures are transient in memory and never retained on disk.'
      };
    } catch (err) {
      const name = err instanceof DOMException ? err.name : '';
      if (name === 'NotAllowedError' || name === 'SecurityError') {
        this.state = 'PERMISSION_DENIED';
      } else if (name === 'NotFoundError' || name === 'OverconstrainedError') {
        this.state = 'UNPLUGGED';
      } else if (name === 'NotReadableError' || name === 'AbortError') {
        this.state = 'BUSY';
      } else {
        this.state = 'ERROR';
      }
      this.stream?.getTracks().forEach((track) => track.stop());
      this.stream = null;
      if (this.videoEl) {
        this.videoEl.srcObject = null;
      }
      this.videoEl = null;
      const detail = err instanceof Error ? ` ${err.message}` : '';
      return {
        state: this.state,
        adapterName: this.name,
        message: `Webcam unavailable (${this.state}). Grant access, reconnect camera, or use non-face fallback.${detail}`
      };
    }
  }

  async captureTestFrame(): Promise<{ capturedAt: string; simulated: boolean; frameDataUrl?: string }> {
    if (this.state !== 'READY' || !this.stream) {
      throw new Error(`Webcam unavailable in state ${this.state}.`);
    }
    const video = this.videoEl;
    if (!video || video.videoWidth === 0 || video.videoHeight === 0) {
      throw new Error('Webcam preview has not produced video frames yet. Wait for the preview and try again.');
    }
    const canvas = document.createElement('canvas');
    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    const ctx = canvas.getContext('2d');
    if (!ctx) {
      throw new Error('Unable to acquire 2D canvas context for frame capture.');
    }
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    const frameDataUrl = canvas.toDataURL('image/jpeg', 0.85);
    return {
      capturedAt: new Date().toISOString(),
      simulated: false,
      frameDataUrl
    };
  }

  async stop(): Promise<CameraStatusSnapshot> {
    if (this.stream) {
      for (const track of this.stream.getTracks()) {
        track.stop();
      }
      this.stream = null;
    }
    if (this.videoEl) {
      this.videoEl.srcObject = null;
      this.videoEl = null;
    }
    this.state = 'IDLE';
    return {
      state: this.state,
      adapterName: this.name,
      message: 'Webcam tracks stopped and released.'
    };
  }

  private waitForVideoFrame(video: HTMLVideoElement): Promise<void> {
    if (video.videoWidth > 0 && video.videoHeight > 0) {
      return Promise.resolve();
    }
    return new Promise((resolve, reject) => {
      let timeout: number;
      const onLoaded = () => {
        window.clearTimeout(timeout);
        resolve();
      };
      timeout = window.setTimeout(() => {
        video.removeEventListener('loadeddata', onLoaded);
        reject(new Error('Webcam started but no video frame arrived. Check camera permissions and try again.'));
      }, 5000);
      video.addEventListener('loadeddata', onLoaded, { once: true });
      if (video.videoWidth > 0 && video.videoHeight > 0) {
        onLoaded();
      }
    });
  }
}
