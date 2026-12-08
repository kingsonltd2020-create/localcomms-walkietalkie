import React from 'react';
import {
  BatteryCharging,
  Radio,
  ShieldAlert,
  Smartphone,
  Trash2,
  UserPlus,
  Users,
  Volume2,
  Wifi,
} from 'lucide-react';
import type { HandsetState, SimPeer } from './AndroidHandsetPreview';

export interface PacketLogEntry {
  id: string;
  time: string;
  direction: 'TX' | 'RX' | 'RELAY';
  type:
    | 'JOIN'
    | 'JOIN_ACK'
    | 'HEARTBEAT'
    | 'PEER_COUNT'
    | 'ROOM_FULL'
    | 'KICK'
    | 'LEAVE'
    | 'TALK_START'
    | 'TALK_END'
    | 'AUDIO';
  peer: string;
  detail: string;
}

interface HotspotBenchProps {
  state: HandsetState;
  virtualPeers: SimPeer[];
  packetLogs: PacketLogEntry[];
  onToggleVirtualPeer: (peerId: string) => void;
  onSimulatePeerSpeak: (peer: SimPeer) => void;
  onAddSimulatedClient: () => void;
  onFillTenClients: () => void;
  onSimulateRoomFullAttempt: () => void;
  onClearLogs: () => void;
  onToggleMinimized: () => void;
  onToggleBatteryOpt: () => void;
}

export const HotspotBench: React.FC<HotspotBenchProps> = ({
  state,
  virtualPeers,
  packetLogs,
  onToggleVirtualPeer,
  onSimulatePeerSpeak,
  onAddSimulatedClient,
  onFillTenClients,
  onSimulateRoomFullAttempt,
  onClearLogs,
  onToggleMinimized,
  onToggleBatteryOpt,
}) => {
  return (
    <div className="space-y-6">
      {/* Cross-tab + Virtual Hotspot explanation */}
      <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-5">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <div className="flex items-center gap-2 text-base font-semibold text-slate-100">
              <Wifi className="h-4 w-4 text-emerald-400" />
              <span>Local Wi-Fi / Hotspot Test Bench (1 Host + 10 Clients)</span>
            </div>
            <p className="mt-1.5 max-w-2xl text-sm leading-relaxed text-slate-400">
              Simulate up to 10 concurrent client devices, test 1-to-10 UDP audio relay, inspect 3s heartbeats and 5s cleanup, or test the 11th-client ROOM_FULL rejection alert.
            </p>
          </div>
          <div className="text-right font-mono text-xs tabular-nums text-slate-400">
            <div>MAX_CLIENTS = 10 · 11 Users</div>
            <div className="mt-0.5 text-slate-500">Heartbeat 3s · Cleanup 5s</div>
          </div>
        </div>

        {/* Background / Screen-Off Simulation Controls */}
        <div className="mt-4 flex flex-wrap items-center gap-3 border-t border-[#263445] pt-4">
          <button
            type="button"
            onClick={onToggleMinimized}
            className={`inline-flex items-center gap-2 rounded-lg border px-3 py-1.5 text-xs font-semibold transition-colors ${
              state.isMinimized
                ? 'border-emerald-500 bg-emerald-500/15 text-emerald-300'
                : 'border-[#2B3A4D] bg-[#0F1721] text-slate-200 hover:border-slate-500'
            }`}
          >
            <Smartphone className="h-3.5 w-3.5" />
            {state.isMinimized ? 'Device Minimized (Show Dashboard)' : 'Minimize / Lock Screen'}
          </button>

          <button
            type="button"
            onClick={onToggleBatteryOpt}
            className={`inline-flex items-center gap-2 rounded-lg border px-3 py-1.5 text-xs font-semibold transition-colors ${
              state.isIgnoringBatteryOpt
                ? 'border-emerald-500/60 bg-emerald-500/10 text-emerald-400'
                : 'border-amber-500/70 bg-amber-500/10 text-amber-300'
            }`}
          >
            <BatteryCharging className="h-3.5 w-3.5" />
            {state.isIgnoringBatteryOpt
              ? 'Battery: Unrestricted'
              : 'Battery: Optimized (Simulate Restriction)'}
          </button>
        </div>
      </div>

      {/* Virtual Field Units (up to 10 slots) */}
      <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-5">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
            <Users className="h-4 w-4 text-emerald-400" />
            <span>Simulated Hotspot Clients ({state.networkClientCount} / 10)</span>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={onAddSimulatedClient}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#2B3A4D] bg-[#0F1721] px-2.5 py-1.5 text-xs font-semibold text-slate-200 transition-colors hover:border-emerald-500"
            >
              <UserPlus className="h-3.5 w-3.5 text-emerald-400" />
              Add Client
            </button>
            <button
              type="button"
              onClick={onFillTenClients}
              className="rounded-lg border border-[#2B3A4D] bg-[#0F1721] px-2.5 py-1.5 text-xs font-semibold text-slate-200 transition-colors hover:border-amber-400"
            >
              Fill 10 / 10
            </button>
            <button
              type="button"
              onClick={onSimulateRoomFullAttempt}
              className="inline-flex items-center gap-1.5 rounded-lg border border-red-500/60 bg-red-500/10 px-2.5 py-1.5 text-xs font-semibold text-red-300 transition-colors hover:bg-red-500/20"
            >
              <ShieldAlert className="h-3.5 w-3.5" />
              Test 11th Client (ROOM_FULL)
            </button>
          </div>
        </div>

        <div className="grid max-h-[340px] gap-3 overflow-y-auto pr-1 sm:grid-cols-2">
          {virtualPeers.map((peer) => {
            const isSpeaking = state.activeSpeaker === peer.name;
            const someoneElseSpeaking =
              state.activeSpeaker !== null && state.activeSpeaker !== peer.name;

            return (
              <div
                key={peer.id}
                className="flex flex-col justify-between rounded-xl border border-[#2B3A4D] bg-[#0F1721] p-3.5"
              >
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <div className="flex items-center gap-2">
                      <Radio className="h-4 w-4 text-slate-400" />
                      <span className="text-sm font-semibold text-slate-100">
                        {peer.name}
                      </span>
                    </div>
                    <div className="mt-0.5 font-mono text-xs tabular-nums text-slate-400">
                      {peer.ipAddress}:{peer.port}
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => onToggleVirtualPeer(peer.id)}
                    className={`rounded-lg border px-2.5 py-1 font-mono text-[11px] font-semibold transition-colors ${
                      peer.isRadioOn
                        ? 'border-emerald-500/60 bg-emerald-500/10 text-emerald-400'
                        : 'border-[#2B3A4D] bg-[#151E28] text-slate-400'
                    }`}
                  >
                    {peer.isRadioOn ? 'RADIO ON' : 'MUTED'}
                  </button>
                </div>

                <div className="mt-3">
                  <button
                    type="button"
                    disabled={
                      !peer.isRadioOn ||
                      !state.isSessionActive ||
                      someoneElseSpeaking ||
                      isSpeaking
                    }
                    onClick={() => onSimulatePeerSpeak(peer)}
                    className={`flex w-full items-center justify-center gap-2 rounded-lg py-2 px-3 text-xs font-semibold transition-colors ${
                      isSpeaking
                        ? 'bg-emerald-500 text-slate-950'
                        : !peer.isRadioOn || !state.isSessionActive || someoneElseSpeaking
                          ? 'cursor-not-allowed bg-[#1C2836] text-slate-500'
                          : 'bg-[#1C2836] text-slate-100 hover:bg-[#243446]'
                    }`}
                  >
                    <Volume2 className="h-3.5 w-3.5" />
                    {isSpeaking
                      ? 'Transmitting (2.4s)...'
                      : 'Simulate Peer Speak'}
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      </div>

      {/* Live UDP Packet Trace */}
      <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-5">
        <div className="mb-3 flex items-center justify-between">
          <h3 className="text-sm font-semibold text-slate-100">
            UDP Control & 1-to-10 Relay Packet Trace
          </h3>
          <button
            type="button"
            onClick={onClearLogs}
            className="inline-flex items-center gap-1.5 rounded-lg px-2.5 py-1 text-xs font-medium text-slate-400 transition-colors hover:bg-[#1C2836] hover:text-slate-200"
          >
            <Trash2 className="h-3.5 w-3.5" />
            Clear
          </button>
        </div>

        {packetLogs.length === 0 ? (
          <div className="rounded-xl border border-[#2B3A4D] bg-[#0F1721] px-4 py-8 text-center text-xs text-slate-400">
            Flip Radio Power ON, add clients, or test an 11th connection to observe JOIN_ACK, HEARTBEAT, PEER_COUNT, ROOM_FULL, and 1-to-10 RELAY datagrams.
          </div>
        ) : (
          <div className="max-h-72 overflow-y-auto rounded-xl border border-[#2B3A4D] bg-[#0F1721]">
            <table className="w-full text-left font-mono text-xs tabular-nums">
              <thead className="sticky top-0 border-b border-[#2B3A4D] bg-[#151E28] text-[11px] text-slate-400">
                <tr>
                  <th className="px-3 py-2 font-medium">Time</th>
                  <th className="px-3 py-2 font-medium">Dir</th>
                  <th className="px-3 py-2 font-medium">Packet</th>
                  <th className="px-3 py-2 font-medium">Peer</th>
                  <th className="px-3 py-2 font-medium">Detail</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#1E2A38]">
                {packetLogs.map((log) => (
                  <tr key={log.id} className="hover:bg-[#151E28]/60">
                    <td className="whitespace-nowrap px-3 py-2 text-slate-500">
                      {log.time}
                    </td>
                    <td
                      className={`whitespace-nowrap px-3 py-2 font-semibold ${
                        log.direction === 'TX'
                          ? 'text-amber-400'
                          : log.direction === 'RELAY'
                            ? 'text-sky-400'
                            : log.type === 'ROOM_FULL' || log.type === 'KICK'
                              ? 'text-red-400'
                              : 'text-emerald-400'
                      }`}
                    >
                      {log.direction}
                    </td>
                    <td className="whitespace-nowrap px-3 py-2 font-semibold text-slate-200">
                      {log.type}
                    </td>
                    <td className="whitespace-nowrap px-3 py-2 text-slate-300">
                      {log.peer}
                    </td>
                    <td className="max-w-[240px] truncate px-3 py-2 text-slate-400">
                      {log.detail}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
