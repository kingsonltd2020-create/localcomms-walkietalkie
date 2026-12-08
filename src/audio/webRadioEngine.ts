// Web Audio + BroadcastChannel simulator mirroring Android UdpAudioEngine behavior

export type MicPermissionState = 'prompt' | 'granted' | 'denied' | 'unavailable';

export interface SimPacketMessage {
  channel: 'localcomms_udp_sim';
  senderId: string;
  senderName: string;
  role: 'HOST' | 'CLIENT';
  hostIp: string;
  port: number;
  type: 'JOIN' | 'LEAVE' | 'TALK_START' | 'TALK_END' | 'AUDIO';
  radioOn?: boolean;
  pcmBase64?: string;
  timestamp: number;
}

class WebRadioAudioEngine {
  private audioCtx: AudioContext | null = null;
  private micStream: MediaStream | null = null;
  private scriptProcessor: ScriptProcessorNode | null = null;
  private micSource: MediaStreamAudioSourceNode | null = null;
  private isCapturing = false;
  private nextPlayTime = 0;

  private ensureContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    if (!this.audioCtx) {
      const Ctx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (!Ctx) return null;
      this.audioCtx = new Ctx({ sampleRate: 16000 });
    }
    if (this.audioCtx.state === 'suspended') {
      void this.audioCtx.resume();
    }
    return this.audioCtx;
  }

  async requestMicrophone(): Promise<MicPermissionState> {
    if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
      return 'unavailable';
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          echoCancellation: true,
          noiseSuppression: true,
          channelCount: 1,
          sampleRate: 16000,
        },
      });
      this.micStream = stream;
      return 'granted';
    } catch {
      return 'denied';
    }
  }

  playKeyUpChirp(): void {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(1180, now);
    osc.frequency.exponentialRampToValueAtTime(1640, now + 0.055);
    gain.gain.setValueAtTime(0.08, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.065);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.07);
  }

  playRogerBeep(): void {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(1420, now);
    osc.frequency.setValueAtTime(980, now + 0.045);
    gain.gain.setValueAtTime(0.07, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.11);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.12);
  }

  playSimulatedPeerBeacon(durationMs = 2400, onLevel?: (lvl: number) => void): () => void {
    const ctx = this.ensureContext();
    if (!ctx) return () => {};
    const now = ctx.currentTime;
    const durSec = durationMs / 1000;

    // Band-limited radio cadence tone + soft static noise floor
    const carrier = ctx.createOscillator();
    const modulator = ctx.createOscillator();
    const modGain = ctx.createGain();
    const masterGain = ctx.createGain();
    const filter = ctx.createBiquadFilter();

    carrier.type = 'sawtooth';
    carrier.frequency.setValueAtTime(220, now);
    carrier.frequency.setValueAtTime(260, now + 0.35);
    carrier.frequency.setValueAtTime(195, now + 0.85);
    carrier.frequency.setValueAtTime(245, now + 1.4);
    carrier.frequency.setValueAtTime(210, now + 1.9);

    modulator.type = 'sine';
    modulator.frequency.setValueAtTime(5.5, now);
    modGain.gain.setValueAtTime(28, now);

    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(1050, now);
    filter.Q.setValueAtTime(2.2, now);

    masterGain.gain.setValueAtTime(0.001, now);
    masterGain.gain.linearRampToValueAtTime(0.045, now + 0.08);
    masterGain.gain.setValueAtTime(0.045, now + Math.max(0.1, durSec - 0.1));
    masterGain.gain.linearRampToValueAtTime(0.001, now + durSec);

    modulator.connect(modGain);
    modGain.connect(carrier.frequency);
    carrier.connect(filter);
    filter.connect(masterGain);
    masterGain.connect(ctx.destination);

    carrier.start(now);
    modulator.start(now);
    carrier.stop(now + durSec);
    modulator.stop(now + durSec);

    let active = true;
    const interval = window.setInterval(() => {
      if (!active) return;
      onLevel?.(0.32 + Math.random() * 0.48);
    }, 90);

    return () => {
      active = false;
      window.clearInterval(interval);
      onLevel?.(0);
      try {
        carrier.stop();
        modulator.stop();
      } catch {
        // already stopped
      }
    };
  }

  async startCapture(
    onAudioChunk: (pcm16Base64: string, level: number) => void
  ): Promise<boolean> {
    if (this.isCapturing) return true;
    const ctx = this.ensureContext();
    if (!ctx) return false;

    if (!this.micStream) {
      const perm = await this.requestMicrophone();
      if (perm !== 'granted') return false;
    }
    if (!this.micStream) return false;

    try {
      this.micSource = ctx.createMediaStreamSource(this.micStream);
      this.scriptProcessor = ctx.createScriptProcessor(1024, 1, 1);

      this.scriptProcessor.onaudioprocess = (event) => {
        if (!this.isCapturing) return;
        const input = event.inputBuffer.getChannelData(0);
        let sum = 0;
        const int16 = new Int16Array(input.length);
        for (let i = 0; i < input.length; i++) {
          const clamped = Math.max(-1, Math.min(1, input[i]));
          sum += Math.abs(clamped);
          int16[i] = clamped < 0 ? clamped * 0x8000 : clamped * 0x7fff;
        }
        const level = Math.min(1, (sum / input.length) * 4.5);
        const bytes = new Uint8Array(int16.buffer);
        let binary = '';
        for (let i = 0; i < bytes.length; i++) {
          binary += String.fromCharCode(bytes[i]);
        }
        onAudioChunk(btoa(binary), level);
      };

      const silentSink = ctx.createGain();
      silentSink.gain.value = 0;
      this.micSource.connect(this.scriptProcessor);
      this.scriptProcessor.connect(silentSink);
      silentSink.connect(ctx.destination);
      this.isCapturing = true;
      return true;
    } catch {
      return false;
    }
  }

  stopCapture(): void {
    this.isCapturing = false;
    try {
      this.scriptProcessor?.disconnect();
      this.micSource?.disconnect();
    } catch {
      // ignore disconnect errors
    }
    this.scriptProcessor = null;
    this.micSource = null;
  }

  playIncomingPcm16(base64: string): number {
    const ctx = this.ensureContext();
    if (!ctx) return 0;

    const binary = atob(base64);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) {
      bytes[i] = binary.charCodeAt(i);
    }
    const int16 = new Int16Array(bytes.buffer);
    const float32 = new Float32Array(int16.length);
    let sum = 0;
    for (let i = 0; i < int16.length; i++) {
      const sample = int16[i] / 0x8000;
      float32[i] = sample;
      sum += Math.abs(sample);
    }

    const buffer = ctx.createBuffer(1, float32.length, 16000);
    buffer.getChannelData(0).set(float32);

    const source = ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(ctx.destination);

    const now = ctx.currentTime;
    if (this.nextPlayTime < now) {
      this.nextPlayTime = now + 0.02;
    }
    source.start(this.nextPlayTime);
    this.nextPlayTime += buffer.duration;

    return Math.min(1, (sum / float32.length) * 4.5);
  }
}

export const webRadioEngine = new WebRadioAudioEngine();
