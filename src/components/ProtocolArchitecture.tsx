import React from 'react';

const PACKET_TYPES = [
  {
    byte: '0x01',
    name: 'JOIN',
    direction: 'Client → Host',
    payload: '<ClientName>|<RadioOnBool>',
    purpose: 'Registers client in ConcurrentHashMap<String, ClientInfo> if < 10 clients; replies JOIN_ACK or ROOM_FULL.',
  },
  {
    byte: '0x02',
    name: 'LEAVE',
    direction: 'Client → Host',
    payload: '<ClientName>',
    purpose: 'Gracefully removes client, frees slot immediately, and broadcasts PEER_COUNT.',
  },
  {
    byte: '0x03',
    name: 'TALK_START',
    direction: 'Speaker → All',
    payload: '<SenderName>',
    purpose: 'Acquires half-duplex channel lock and switches receivers to RECEIVING state.',
  },
  {
    byte: '0x04',
    name: 'TALK_END',
    direction: 'Speaker → All',
    payload: '<SenderName>',
    purpose: 'Releases half-duplex channel lock so other peers can transmit.',
  },
  {
    byte: '0x05',
    name: 'PEER_COUNT',
    direction: 'Host → Clients',
    payload: '<CurrentCount>/10|<ActiveSpeaker>',
    purpose: 'Broadcasts active client count whenever a client joins, leaves, or times out.',
  },
  {
    byte: '0x06',
    name: 'AUDIO',
    direction: 'Speaker → Host → 1..10 Peers',
    payload: '[NameLen:1B][Name][Seq:4B][PCM16:1280B]',
    purpose: '40ms 16kHz Mono PCM frame relayed by Host in a non-blocking loop (excluding sender IP:Port).',
  },
  {
    byte: '0x07',
    name: 'HEARTBEAT',
    direction: 'Client → Host (3s)',
    payload: '<Name>:<RadioOnBoolean>',
    purpose: 'Refreshes lastHeartbeatTimestamp; Host 5s cleanup job drops clients silent > 10s.',
  },
  {
    byte: '0x08',
    name: 'JOIN_ACK',
    direction: 'Host → Client',
    payload: '<CurrentCount>/10',
    purpose: 'Confirms client registration and returns active slot count out of 10.',
  },
  {
    byte: '0x09',
    name: 'ROOM_FULL',
    direction: 'Host → 11th Client',
    payload: 'Network Full: Maximum 10 client devices connected',
    purpose: 'Rejects 11th client attempt when MAX_CLIENTS (10) is reached.',
  },
  {
    byte: '0x0A',
    name: 'KICK',
    direction: 'Host → Client',
    payload: 'Removed by Host',
    purpose: 'Frees a client slot manually from the Host Connected Devices list.',
  },
];

const PERMISSIONS = [
  { name: 'RECORD_AUDIO', scope: 'Runtime + Foreground', purpose: 'AudioRecord microphone capture for Push-to-Talk.' },
  { name: 'INTERNET', scope: 'Install-time', purpose: 'Required by Android OS to open local DatagramSocket UDP sockets.' },
  { name: 'ACCESS_NETWORK_STATE', scope: 'Install-time', purpose: 'Inspect active local network interfaces.' },
  { name: 'ACCESS_WIFI_STATE', scope: 'Install-time', purpose: 'Detect local Wi-Fi / Hotspot IPv4 address via WifiManager.' },
  { name: 'CHANGE_WIFI_MULTICAST_STATE', scope: 'Install-time', purpose: 'Permits local subnet broadcast/multicast socket operations.' },
  { name: 'FOREGROUND_SERVICE', scope: 'Install-time', purpose: 'Allows WalkieTalkieService to stay alive in background.' },
  { name: 'FOREGROUND_SERVICE_MICROPHONE', scope: 'Android 14+ FGS', purpose: 'Required foregroundServiceType for background mic capture.' },
  { name: 'FOREGROUND_SERVICE_MEDIA_PLAYBACK', scope: 'Android 14+ FGS', purpose: 'Required foregroundServiceType for continuous background AudioTrack playback.' },
  { name: 'POST_NOTIFICATIONS', scope: 'Runtime (API 33+)', purpose: 'Displays persistent ongoing radio notification with Turn Radio OFF control.' },
  { name: 'WAKE_LOCK', scope: 'Install-time', purpose: 'Holds PARTIAL_WAKE_LOCK & WIFI_MODE_FULL_HIGH_PERF while radio is ON.' },
  { name: 'REQUEST_IGNORE_BATTERY_OPTIMIZATIONS', scope: 'User Prompt', purpose: 'Exempts WalkieTalkieService from Android Doze network/CPU throttling.' },
];

export const ProtocolArchitecture: React.FC = () => {
  return (
    <div className="space-y-8">
      {/* Architecture Summary Cards */}
      <div className="grid gap-5 md:grid-cols-3">
        <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-5">
          <div className="text-xs font-semibold text-emerald-400">01. Audio Pipeline</div>
          <h3 className="mt-1.5 text-base font-bold text-slate-100">
            16 kHz Mono PCM16
          </h3>
          <p className="mt-2 text-sm leading-relaxed text-slate-400">
            AudioRecord captures 1280-byte (40ms) frames with hardware AcousticEchoCanceler and NoiseSuppressor attached when supported. AudioTrack plays incoming frames via MODE_STREAM.
          </p>
        </div>

        <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-5">
          <div className="text-xs font-semibold text-emerald-400">02. Hub-and-Spoke Relay</div>
          <h3 className="mt-1.5 text-base font-bold text-slate-100">
            Zero-Internet UDP
          </h3>
          <p className="mt-2 text-sm leading-relaxed text-slate-400">
            Host binds DatagramSocket on port 50005, tracks peers from 3-second JOIN heartbeats, and relays incoming audio datagrams exclusively to peers whose Radio Power is ON.
          </p>
        </div>

        <div className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-5">
          <div className="text-xs font-semibold text-emerald-400">03. Channel Discipline</div>
          <h3 className="mt-1.5 text-base font-bold text-slate-100">
            Half-Duplex Lock
          </h3>
          <p className="mt-2 text-sm leading-relaxed text-slate-400">
            TALK_START acquires the channel lock and mutes simultaneous PTT attempts on other devices until TALK_END arrives (with a 1.5s inactivity safeguard against dropped UDP packets).
          </p>
        </div>
      </div>

      {/* Binary Datagram Framing Table */}
      <div className="overflow-hidden rounded-2xl border border-[#2B3A4D] bg-[#151E28]">
        <div className="border-b border-[#2B3A4D] px-5 py-4">
          <h3 className="text-base font-bold text-slate-100">
            Offline UDP Datagram Protocol
          </h3>
          <p className="mt-0.5 text-xs text-slate-400">
            Single-byte packet header keeps control messages and raw 16kHz PCM frames under 1472-byte MTU.
          </p>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-[#2B3A4D] bg-[#101822] text-xs text-slate-400">
              <tr>
                <th className="px-5 py-3 font-medium">Byte</th>
                <th className="px-5 py-3 font-medium">Type</th>
                <th className="px-5 py-3 font-medium">Direction</th>
                <th className="px-5 py-3 font-medium">Payload Layout</th>
                <th className="px-5 py-3 font-medium">Behavior</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#223040]">
              {PACKET_TYPES.map((pkt) => (
                <tr key={pkt.byte} className="hover:bg-[#1A2532]/60">
                  <td className="whitespace-nowrap px-5 py-3 font-mono text-xs font-bold text-emerald-400">
                    {pkt.byte}
                  </td>
                  <td className="whitespace-nowrap px-5 py-3 font-mono text-xs font-semibold text-slate-100">
                    {pkt.name}
                  </td>
                  <td className="whitespace-nowrap px-5 py-3 text-xs text-slate-300">
                    {pkt.direction}
                  </td>
                  <td className="whitespace-nowrap px-5 py-3 font-mono text-xs text-amber-300">
                    {pkt.payload}
                  </td>
                  <td className="px-5 py-3 text-xs text-slate-400">{pkt.purpose}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* Android Manifest Permissions Table */}
      <div className="overflow-hidden rounded-2xl border border-[#2B3A4D] bg-[#151E28]">
        <div className="border-b border-[#2B3A4D] px-5 py-4">
          <h3 className="text-base font-bold text-slate-100">
            AndroidManifest.xml & Foreground Service Permissions
          </h3>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-[#2B3A4D] bg-[#101822] text-xs text-slate-400">
              <tr>
                <th className="px-5 py-3 font-medium">Permission</th>
                <th className="px-5 py-3 font-medium">Enforcement</th>
                <th className="px-5 py-3 font-medium">Purpose</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#223040]">
              {PERMISSIONS.map((perm) => (
                <tr key={perm.name} className="hover:bg-[#1A2532]/60">
                  <td className="whitespace-nowrap px-5 py-3 font-mono text-xs font-semibold text-slate-100">
                    {perm.name}
                  </td>
                  <td className="whitespace-nowrap px-5 py-3 text-xs text-slate-300">
                    {perm.scope}
                  </td>
                  <td className="px-5 py-3 text-xs text-slate-400">{perm.purpose}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
