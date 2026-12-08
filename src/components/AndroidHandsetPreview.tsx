import React, { useState } from 'react';
import {
  ArrowLeft,
  BatteryWarning,
  Check,
  Copy,
  Mic,
  MicOff,
  Power,
  Radio,
  RefreshCw,
  Settings,
  ShieldCheck,
  Volume2,
  Waves,
} from 'lucide-react';
import type { MicPermissionState } from '../audio/webRadioEngine';

export type NetworkRole = 'HOST' | 'CLIENT';

export interface SimPeer {
  id: string;
  name: string;
  ipAddress: string;
  port: number;
  isRadioOn: boolean;
  isSimulated?: boolean;
}

export interface HandsetState {
  isRadioOn: boolean;
  isSessionActive: boolean;
  role: NetworkRole;
  localIp: string;
  targetHostIp: string;
  port: number;
  displayName: string;
  connectedPeers: SimPeer[];
  networkClientCount: number;
  maxClients: number;
  isTransmitting: boolean;
  activeSpeaker: string | null;
  audioLevel: number;
  micPermission: MicPermissionState;
  isMinimized: boolean;
  isIgnoringBatteryOpt: boolean;
  isRoomFull: boolean;
  roomFullMessage: string | null;
}

interface AndroidHandsetPreviewProps {
  state: HandsetState;
  onToggleRadio: (next: boolean) => void;
  onStartPtt: () => void;
  onStopPtt: () => void;
  onRequestMic: () => Promise<void>;
  onStartHosting: (port: number, displayName: String) => void;
  onStopSession: () => void;
  onSaveAndConnect: (displayName: string, hostIp: string, port: number) => void;
  onRefreshIp: () => void;
  onSetMinimized: (minimized: boolean) => void;
  onRequestBatteryExemption: () => void;
  onKickClient: (clientId: string) => void;
  onDismissRoomFull: () => void;
}

export const AndroidHandsetPreview: React.FC<AndroidHandsetPreviewProps> = ({
  state,
  onToggleRadio,
  onStartPtt,
  onStopPtt,
  onRequestMic,
  onStartHosting,
  onStopSession,
  onSaveAndConnect,
  onRefreshIp,
  onSetMinimized,
  onRequestBatteryExemption,
  onKickClient,
  onDismissRoomFull,
}) => {
  const [screen, setScreen] = useState<'dashboard' | 'network'>('dashboard');
  const [configTab, setConfigTab] = useState<'HOST' | 'CLIENT'>(state.role);
  const [copied, setCopied] = useState(false);

  const [hostName, setHostName] = useState(state.displayName);
  const [hostPort, setHostPort] = useState(String(state.port));
  const [clientName, setClientName] = useState(state.displayName);
  const [clientHostIp, setClientHostIp] = useState(state.targetHostIp);
  const [clientPort, setClientPort] = useState(String(state.port));

  const isLockedByRemote =
    state.activeSpeaker !== null &&
    state.activeSpeaker !== state.displayName &&
    !state.isTransmitting;

  const isReceiving =
    state.isRadioOn && !state.isTransmitting && state.activeSpeaker !== null;

  const statusLabel = !state.isRadioOn
    ? 'RADIO OFF'
    : state.isTransmitting
      ? 'TRANSMITTING...'
      : isReceiving
        ? `RECEIVING from ${state.activeSpeaker}`
        : 'STANDBY - Listening';

  const statusColorClass = !state.isRadioOn
    ? 'text-slate-400'
    : state.isTransmitting
      ? 'text-amber-400'
      : 'text-emerald-400';

  const activeAddress =
    state.role === 'HOST'
      ? `${state.localIp}:${state.port}`
      : `${state.targetHostIp}:${state.port}`;

  const handleCopyIp = () => {
    void navigator.clipboard?.writeText(state.localIp);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1800);
  };

  return (
    <div className="mx-auto w-full max-w-[390px] rounded-[40px] border-[6px] border-[#1F2C3D] bg-[#0B1117] p-2 shadow-2xl">
      {/* Subtle Android status bar */}
      <div className="flex items-center justify-between px-5 pt-2 pb-1 text-[11px] font-mono tabular-nums text-slate-400">
        <span>14:22</span>
        <div className="h-3.5 w-20 rounded-full bg-[#151E28]" />
        <span>Wi-Fi · Offline</span>
      </div>

      <div className="relative flex min-h-[680px] flex-col overflow-hidden rounded-[30px] bg-[#0B1117]">
        {state.isMinimized ? (
          <div className="flex flex-1 flex-col justify-between bg-[#070B10] px-4 py-8">
            <div className="space-y-6">
              <div className="text-center">
                <div className="font-mono text-4xl font-semibold tabular-nums text-slate-200">
                  14:22
                </div>
                <div className="mt-1 text-xs text-slate-400">
                  Android Lock Screen · App Minimized
                </div>
              </div>

              {state.isRadioOn ? (
                <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-4 shadow-lg">
                  <button
                    type="button"
                    onClick={() => onSetMinimized(false)}
                    className="w-full text-left"
                  >
                    <div className="flex items-center justify-between text-xs text-slate-400">
                      <span className="inline-flex items-center gap-1.5 font-medium text-emerald-400">
                        <Radio className="h-3.5 w-3.5" />
                        LocalComms · {state.role}
                      </span>
                      <span className="font-mono">Ongoing</span>
                    </div>
                    <div className="mt-1.5 text-sm font-semibold text-slate-100">
                      {isReceiving
                        ? `Receiving voice from ${state.activeSpeaker}`
                        : `Radio ON • Listening on ${activeAddress}`}
                    </div>
                    <div className="mt-1 text-xs text-slate-400">
                      Tap notification to open Walkie-Talkie Dashboard
                    </div>
                  </button>

                  {isReceiving && (
                    <div className="mt-3 h-1.5 w-full overflow-hidden rounded-full bg-[#0B1117]">
                      <div
                        className="h-full bg-emerald-400 transition-all duration-75"
                        style={{ width: `${Math.round(state.audioLevel * 100)}%` }}
                      />
                    </div>
                  )}

                  <div className="mt-3 flex items-center justify-between border-t border-[#263445] pt-2.5">
                    <span className="font-mono text-[11px] text-slate-400">
                      WakeLock · Wi-Fi High-Perf
                    </span>
                    <button
                      type="button"
                      onClick={() => onToggleRadio(false)}
                      className="rounded-lg bg-red-600/20 px-3 py-1 text-xs font-semibold text-red-300 transition-colors hover:bg-red-600/30"
                    >
                      Turn Radio OFF
                    </button>
                  </div>
                </div>
              ) : (
                <div className="rounded-2xl border border-[#263445] bg-[#111922] p-4 text-center text-xs text-slate-400">
                  Radio Power is OFF. Foreground service stopped and no background notifications active.
                </div>
              )}
            </div>

            <button
              type="button"
              onClick={() => onSetMinimized(false)}
              className="mx-auto rounded-xl border border-[#2B3A4D] bg-[#151E28] px-5 py-2.5 text-xs font-semibold text-slate-100 transition-colors hover:bg-[#1C2836]"
            >
              Reopen LocalComms
            </button>
          </div>
        ) : screen === 'dashboard' ? (
          <>
            {/* Screen 1 Top App Bar */}
            <div className="flex h-14 items-center justify-between px-5">
              <h2 className="text-xl font-bold tracking-tight text-slate-100">
                LocalComms
              </h2>
              <button
                type="button"
                onClick={() => {
                  setConfigTab(state.role);
                  setHostName(state.displayName);
                  setHostPort(String(state.port));
                  setClientName(state.displayName);
                  setClientHostIp(state.targetHostIp);
                  setClientPort(String(state.port));
                  setScreen('network');
                }}
                aria-label="Open Network Setup"
                className="flex h-11 w-11 items-center justify-center rounded-full text-slate-200 transition-colors hover:bg-[#1C2836] focus-visible:outline-2 focus-visible:outline-emerald-400"
              >
                <Settings className="h-5 w-5" />
              </button>
            </div>

            <div className="flex flex-1 flex-col justify-between px-4 pt-2 pb-5">
              <div className="space-y-3.5">
                {/* Master Radio Power Toggle Card */}
                <div
                  className={`flex items-center justify-between rounded-2xl border px-4 py-3.5 transition-colors duration-150 ${
                    state.isRadioOn
                      ? 'border-emerald-500/80 bg-[#0E241E]'
                      : 'border-[#2B3A4D] bg-[#151E28]'
                  }`}
                >
                  <div className="flex items-center gap-3">
                    <div
                      className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full ${
                        state.isRadioOn
                          ? 'bg-emerald-500/20 text-emerald-400'
                          : 'bg-[#1C2836] text-slate-400'
                      }`}
                    >
                      <Power className="h-5 w-5" />
                    </div>
                    <div>
                      <div className="text-[15px] font-semibold text-slate-100">
                        {state.isRadioOn ? 'Radio Power ON' : 'Radio Power OFF'}
                      </div>
                      <div className="text-xs text-slate-400">
                        {state.isRadioOn
                          ? 'Active & listening on network'
                          : 'Audio muted & PTT locked'}
                      </div>
                    </div>
                  </div>

                  <button
                    type="button"
                    role="switch"
                    aria-checked={state.isRadioOn}
                    aria-label="Master Radio Power Toggle"
                    onClick={() => onToggleRadio(!state.isRadioOn)}
                    className={`relative inline-flex h-7 w-12 shrink-0 cursor-pointer items-center rounded-full border transition-colors duration-150 focus-visible:outline-2 focus-visible:outline-emerald-400 ${
                      state.isRadioOn
                        ? 'border-emerald-400 bg-emerald-500'
                        : 'border-[#334155] bg-[#1C2836]'
                    }`}
                  >
                    <span
                      className={`inline-block h-5 w-5 transform rounded-full bg-white transition-transform duration-150 ${
                        state.isRadioOn ? 'translate-x-6' : 'translate-x-1'
                      }`}
                    />
                  </button>
                </div>

                {/* Live Status Display Card */}
                <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-4">
                  <div className="flex items-center justify-between gap-2">
                    <div className={`flex items-center gap-2 text-sm font-bold ${statusColorClass}`}>
                      {state.isTransmitting ? (
                        <Waves className="h-4 w-4 shrink-0" />
                      ) : isReceiving ? (
                        <Volume2 className="h-4 w-4 shrink-0" />
                      ) : (
                        <Mic className="h-4 w-4 shrink-0" />
                      )}
                      <span className="truncate">{statusLabel}</span>
                    </div>
                    <span className="font-mono text-xs font-semibold text-slate-400">
                      {state.role}
                    </span>
                  </div>

                  <div className="mt-3.5 flex items-end justify-between border-t border-[#263445] pt-3">
                    <div>
                      <div className="text-[11px] font-medium tracking-wide text-slate-500">
                        {state.role === 'HOST' ? 'Host Endpoint' : 'Target Host'}
                      </div>
                      <div className="font-mono text-sm font-semibold tabular-nums text-slate-100">
                        {activeAddress}
                      </div>
                    </div>
                    <div className="text-right">
                      <div className="text-[11px] font-medium tracking-wide text-slate-500">
                        Network Capacity
                      </div>
                      <div
                        className={`font-mono text-xs font-bold tabular-nums ${
                          state.networkClientCount >= state.maxClients
                            ? 'text-amber-400'
                            : state.networkClientCount > 0
                              ? 'text-emerald-400'
                              : 'text-slate-400'
                        }`}
                      >
                        {state.networkClientCount} / {state.maxClients} Clients Online
                      </div>
                    </div>
                  </div>

                  {/* Audio meter bar */}
                  <div className="mt-3 h-1.5 w-full overflow-hidden rounded-full bg-[#0B1117]">
                    <div
                      className={`h-full transition-all duration-75 ${
                        state.isTransmitting
                          ? 'bg-amber-400'
                          : isReceiving
                            ? 'bg-emerald-400'
                            : 'bg-transparent'
                      }`}
                      style={{ width: `${Math.round(state.audioLevel * 100)}%` }}
                    />
                  </div>
                </div>

                {/* Background Mode & Battery Optimization Guard */}
                {(state.isRadioOn || !state.isIgnoringBatteryOpt) && (
                  <div
                    className={`rounded-xl border px-3.5 py-2.5 ${
                      !state.isIgnoringBatteryOpt
                        ? 'border-amber-500/70 bg-[#2C1A09]'
                        : 'border-emerald-500/60 bg-[#0E241E]'
                    }`}
                  >
                    {state.isRadioOn && (
                      <div className="flex items-center gap-2 text-xs font-semibold text-emerald-400">
                        <ShieldCheck className="h-4 w-4 shrink-0" />
                        <span>Background Listening Active · WakeLock & Wi-Fi Lock</span>
                      </div>
                    )}
                    {!state.isIgnoringBatteryOpt && (
                      <div className="mt-1.5 flex items-center justify-between gap-2">
                        <div className="flex items-center gap-1.5 text-[11px] text-amber-200">
                          <BatteryWarning className="h-3.5 w-3.5 shrink-0 text-amber-400" />
                          <span>Battery optimization may pause background sockets.</span>
                        </div>
                        <button
                          type="button"
                          onClick={onRequestBatteryExemption}
                          className="shrink-0 rounded-md border border-amber-400 px-2 py-1 text-[11px] font-semibold text-amber-300 transition-colors hover:bg-amber-400/10"
                        >
                          Unrestrict
                        </button>
                      </div>
                    )}
                  </div>
                )}

                {/* Runtime Permission Prompt if denied */}
                {state.micPermission === 'denied' && (
                  <div className="rounded-xl border border-amber-500/80 bg-[#2C1A09] p-3.5">
                    <div className="text-xs font-bold text-amber-400">
                      Microphone Permission Denied
                    </div>
                    <p className="mt-1 text-xs text-slate-200">
                      Grant browser microphone access to stream real voice, or use the Simulated Peer Bench to test receiving.
                    </p>
                    <button
                      type="button"
                      onClick={() => void onRequestMic()}
                      className="mt-2.5 rounded-lg bg-amber-500 px-3 py-1.5 text-xs font-semibold text-slate-950 transition-colors hover:bg-amber-400"
                    >
                      Retry Mic Permission
                    </button>
                  </div>
                )}
              </div>

              {/* Center Circular Push-to-Talk Button */}
              <div className="my-4 flex flex-col items-center justify-center">
                <div className="relative flex h-56 w-56 items-center justify-center">
                  {(state.isTransmitting || isReceiving) && (
                    <div
                      className={`absolute h-52 w-52 animate-ping rounded-full opacity-20 ${
                        state.isTransmitting ? 'bg-amber-500' : 'bg-emerald-500'
                      }`}
                    />
                  )}
                  <button
                    type="button"
                    disabled={!state.isRadioOn || !state.isSessionActive || isLockedByRemote}
                    onPointerDown={(e) => {
                      if (!state.isRadioOn || !state.isSessionActive || isLockedByRemote) return;
                      e.currentTarget.setPointerCapture(e.pointerId);
                      onStartPtt();
                    }}
                    onPointerUp={() => {
                      if (state.isTransmitting) onStopPtt();
                    }}
                    onPointerCancel={() => {
                      if (state.isTransmitting) onStopPtt();
                    }}
                    className={`relative flex h-48 w-48 select-none flex-col items-center justify-center rounded-full border-2 transition-transform duration-100 active:scale-[0.97] focus-visible:outline-2 focus-visible:outline-emerald-400 ${
                      !state.isRadioOn
                        ? 'cursor-not-allowed border-[#2B3A4D] bg-[#151E28] text-slate-500'
                        : state.isTransmitting
                          ? 'border-4 border-amber-400 bg-red-600 text-white shadow-[0_0_32px_rgba(239,68,68,0.45)]'
                          : isLockedByRemote
                            ? 'cursor-not-allowed border-emerald-500/60 bg-[#13221D] text-emerald-300'
                            : 'cursor-pointer border-emerald-500 bg-[#162230] text-slate-100 hover:bg-[#1B2A3B]'
                    }`}
                  >
                    {state.isRadioOn ? (
                      <Mic
                        className={`h-12 w-12 ${
                          state.isTransmitting ? 'text-white' : 'text-emerald-400'
                        }`}
                      />
                    ) : (
                      <MicOff className="h-12 w-12 text-slate-500" />
                    )}
                    <span className="mt-3 text-sm font-bold tracking-wide">
                      {!state.isRadioOn
                        ? 'RADIO OFF'
                        : state.isTransmitting
                          ? 'TRANSMITTING'
                          : isLockedByRemote
                            ? 'CHANNEL BUSY'
                            : 'HOLD TO SPEAK'}
                    </span>
                  </button>
                </div>

                <p className="mt-2 text-center text-xs text-slate-400">
                  {!state.isRadioOn
                    ? 'Switch Radio Power ON to listen and speak'
                    : isLockedByRemote
                      ? `${state.activeSpeaker} holds the channel`
                      : state.isTransmitting
                        ? 'Release to return to standby'
                        : 'Press & hold button (or Spacebar) to transmit'}
                </p>
              </div>

              <div className="text-center font-mono text-[11px] text-slate-500">
                {state.displayName} · 16 kHz Mono PCM · UDP
              </div>
            </div>
          </>
        ) : (
          /* Screen 2: Network Configuration */
          <div className="flex flex-1 flex-col">
            <div className="flex h-14 items-center gap-3 px-4">
              <button
                type="button"
                onClick={() => setScreen('dashboard')}
                aria-label="Back to Dashboard"
                className="flex h-11 w-11 items-center justify-center rounded-full text-slate-200 transition-colors hover:bg-[#1C2836]"
              >
                <ArrowLeft className="h-5 w-5" />
              </button>
              <h2 className="text-lg font-bold text-slate-100">Network Setup</h2>
            </div>

            {/* Mode Selector Tabs */}
            <div className="grid grid-cols-2 border-b border-[#2B3A4D] bg-[#151E28]">
              <button
                type="button"
                onClick={() => setConfigTab('HOST')}
                className={`py-3 text-xs font-semibold transition-colors whitespace-nowrap ${
                  configTab === 'HOST'
                    ? 'border-b-2 border-emerald-400 text-emerald-400'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                Host Network (Admin)
              </button>
              <button
                type="button"
                onClick={() => setConfigTab('CLIENT')}
                className={`py-3 text-xs font-semibold transition-colors whitespace-nowrap ${
                  configTab === 'CLIENT'
                    ? 'border-b-2 border-emerald-400 text-emerald-400'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                Join Network
              </button>
            </div>

            <div className="flex-1 overflow-y-auto p-4">
              {configTab === 'HOST' ? (
                <div className="space-y-4">
                  <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-4">
                    <div className="text-[11px] font-semibold tracking-wide text-slate-500">
                      DETECTED LOCAL WI-FI / HOTSPOT IP
                    </div>
                    <div className="mt-1 font-mono text-2xl font-bold tabular-nums text-emerald-400">
                      {state.localIp}
                    </div>
                    <div className="mt-3 flex gap-2">
                      <button
                        type="button"
                        onClick={handleCopyIp}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-[#2B3A4D] bg-[#1C2836] px-3 py-1.5 text-xs font-medium text-slate-200 transition-colors hover:border-slate-500"
                      >
                        {copied ? (
                          <Check className="h-3.5 w-3.5 text-emerald-400" />
                        ) : (
                          <Copy className="h-3.5 w-3.5" />
                        )}
                        {copied ? 'Copied' : 'Copy IP'}
                      </button>
                      <button
                        type="button"
                        onClick={onRefreshIp}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-[#2B3A4D] bg-[#1C2836] px-3 py-1.5 text-xs font-medium text-slate-200 transition-colors hover:border-slate-500"
                      >
                        <RefreshCw className="h-3.5 w-3.5" />
                        Detect IP
                      </button>
                    </div>
                  </div>

                  <div>
                    <label className="mb-1.5 block text-xs font-medium text-slate-400">
                      Host Callsign
                    </label>
                    <input
                      type="text"
                      value={hostName}
                      onChange={(e) => setHostName(e.target.value)}
                      className="w-full rounded-xl border border-[#2B3A4D] bg-[#151E28] px-3.5 py-2.5 text-sm text-slate-100 focus:border-emerald-400 focus:outline-none"
                    />
                  </div>

                  <div>
                    <label className="mb-1.5 block text-xs font-medium text-slate-400">
                      UDP Port
                    </label>
                    <input
                      type="text"
                      inputMode="numeric"
                      value={hostPort}
                      onChange={(e) => setHostPort(e.target.value.replace(/\D/g, '').slice(0, 5))}
                      className="w-full rounded-xl border border-[#2B3A4D] bg-[#151E28] px-3.5 py-2.5 font-mono text-sm text-slate-100 focus:border-emerald-400 focus:outline-none"
                    />
                  </div>

                  {state.isSessionActive && state.role === 'HOST' ? (
                    <button
                      type="button"
                      onClick={onStopSession}
                      className="w-full rounded-xl bg-red-600 py-3 text-sm font-bold text-white transition-colors hover:bg-red-500"
                    >
                      Stop Hosting
                    </button>
                  ) : (
                    <button
                      type="button"
                      onClick={() => {
                        const portNum = Math.min(65535, Math.max(1024, Number(hostPort) || 50005));
                        onStartHosting(portNum, hostName);
                        setScreen('dashboard');
                      }}
                      className="w-full rounded-xl bg-emerald-500 py-3 text-sm font-bold text-slate-950 transition-colors hover:bg-emerald-400"
                    >
                      Start Hosting
                    </button>
                  )}

                  <div className="pt-2">
                    <div className="mb-2.5 flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-slate-400">
                        Client Slots
                      </span>
                      <span
                        className={`rounded-lg border px-2.5 py-1 font-mono text-[11px] font-bold tabular-nums ${
                          state.networkClientCount >= state.maxClients
                            ? 'border-amber-500/70 bg-amber-500/15 text-amber-300'
                            : 'border-emerald-500/60 bg-emerald-500/10 text-emerald-400'
                        }`}
                      >
                        Connected Devices: {state.networkClientCount} / {state.maxClients}
                      </span>
                    </div>
                    {state.connectedPeers.length === 0 ? (
                      <div className="rounded-xl border border-[#2B3A4D] bg-[#151E28] p-3.5 text-xs text-slate-400">
                        No clients registered yet (0 / {state.maxClients}). Clients send JOIN to {state.localIp}:{state.port}.
                      </div>
                    ) : (
                      <div className="max-h-60 space-y-2 overflow-y-auto pr-1">
                        {state.connectedPeers.map((peer) => {
                          const isSpeaking = state.activeSpeaker === peer.name;
                          const statusText = isSpeaking
                            ? 'Speaking'
                            : peer.isRadioOn
                              ? 'Listening'
                              : 'Radio OFF';
                          return (
                            <div
                              key={peer.id}
                              className="flex items-center justify-between gap-2 rounded-xl border border-[#2B3A4D] bg-[#151E28] px-3 py-2.5"
                            >
                              <div className="min-w-0">
                                <div className="truncate text-sm font-semibold text-slate-100">
                                  {peer.name}
                                </div>
                                <div className="flex items-center gap-1.5 font-mono text-[11px] text-slate-400">
                                  <span className="truncate">
                                    {peer.ipAddress}:{peer.port}
                                  </span>
                                  <span>·</span>
                                  <span
                                    className={
                                      isSpeaking
                                        ? 'font-semibold text-amber-400'
                                        : peer.isRadioOn
                                          ? 'font-semibold text-emerald-400'
                                          : 'text-slate-500'
                                    }
                                  >
                                    {statusText}
                                  </span>
                                </div>
                              </div>
                              <button
                                type="button"
                                onClick={() => onKickClient(peer.id)}
                                className="shrink-0 rounded-lg border border-red-500/60 px-2.5 py-1 text-[11px] font-bold text-red-400 transition-colors hover:bg-red-500/15"
                              >
                                Kick
                              </button>
                            </div>
                          );
                        })}
                      </div>
                    )}
                  </div>
                </div>
              ) : (
                <div className="space-y-4">
                  {state.isSessionActive && state.role === 'CLIENT' && (
                    <div className="flex items-center justify-between rounded-xl border border-emerald-500/60 bg-[#0E241E] px-3.5 py-2.5">
                      <span className="text-xs font-semibold text-emerald-400">
                        Connected to Host
                      </span>
                      <span className="font-mono text-xs font-bold tabular-nums text-slate-100">
                        {state.networkClientCount} / {state.maxClients} Clients Online
                      </span>
                    </div>
                  )}
                  <div>
                    <label className="mb-1.5 block text-xs font-medium text-slate-400">
                      User Name / Callsign
                    </label>
                    <input
                      type="text"
                      value={clientName}
                      onChange={(e) => setClientName(e.target.value)}
                      placeholder="e.g. Bravo-02"
                      className="w-full rounded-xl border border-[#2B3A4D] bg-[#151E28] px-3.5 py-2.5 text-sm text-slate-100 focus:border-emerald-400 focus:outline-none"
                    />
                  </div>

                  <div>
                    <label className="mb-1.5 block text-xs font-medium text-slate-400">
                      Host IP Address
                    </label>
                    <input
                      type="text"
                      value={clientHostIp}
                      onChange={(e) => setClientHostIp(e.target.value)}
                      placeholder="192.168.43.1"
                      className="w-full rounded-xl border border-[#2B3A4D] bg-[#151E28] px-3.5 py-2.5 font-mono text-sm text-slate-100 focus:border-emerald-400 focus:outline-none"
                    />
                  </div>

                  <div>
                    <label className="mb-1.5 block text-xs font-medium text-slate-400">
                      Port Number
                    </label>
                    <input
                      type="text"
                      inputMode="numeric"
                      value={clientPort}
                      onChange={(e) => setClientPort(e.target.value.replace(/\D/g, '').slice(0, 5))}
                      className="w-full rounded-xl border border-[#2B3A4D] bg-[#151E28] px-3.5 py-2.5 font-mono text-sm text-slate-100 focus:border-emerald-400 focus:outline-none"
                    />
                  </div>

                  <button
                    type="button"
                    onClick={() => {
                      const portNum = Math.min(65535, Math.max(1024, Number(clientPort) || 50005));
                      onSaveAndConnect(clientName || 'Client-01', clientHostIp || '192.168.43.1', portNum);
                      setScreen('dashboard');
                    }}
                    className="w-full rounded-xl bg-emerald-500 py-3 text-sm font-bold text-slate-950 transition-colors hover:bg-emerald-400"
                  >
                    Save & Connect
                  </button>

                  {state.isSessionActive && state.role === 'CLIENT' && (
                    <button
                      type="button"
                      onClick={onStopSession}
                      className="w-full rounded-xl border border-red-500/80 py-2.5 text-sm font-semibold text-red-400 transition-colors hover:bg-red-500/10"
                    >
                      Disconnect
                    </button>
                  )}
                </div>
              )}
            </div>
          </div>
        )}

        {/* ROOM_FULL Alert Dialog inside Handset */}
        {state.isRoomFull && (
          <div className="absolute inset-0 z-30 flex items-center justify-center bg-black/70 p-6 backdrop-blur-xs">
            <div className="w-full rounded-2xl border border-red-500/70 bg-[#1C2836] p-5 shadow-2xl">
              <div className="text-base font-bold text-red-400">Network Full</div>
              <p className="mt-2 text-sm text-slate-200">
                {state.roomFullMessage ??
                  'Network Full: Maximum 10 client devices connected'}
              </p>
              <div className="mt-4 flex justify-end">
                <button
                  type="button"
                  onClick={onDismissRoomFull}
                  className="rounded-xl bg-amber-500 px-4 py-2 text-xs font-bold text-slate-950 transition-colors hover:bg-amber-400"
                >
                  OK
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
