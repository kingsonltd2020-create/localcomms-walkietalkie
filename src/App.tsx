import { useCallback, useEffect, useRef, useState } from 'react';
import { Download } from 'lucide-react';
import {
  AndroidHandsetPreview,
  type HandsetState,
  type NetworkRole,
  type SimPeer,
} from './components/AndroidHandsetPreview';
import { HotspotBench, type PacketLogEntry } from './components/HotspotBench';
import { SourceExplorer } from './components/SourceExplorer';
import { ProtocolArchitecture } from './components/ProtocolArchitecture';
import {
  webRadioEngine,
  type MicPermissionState,
  type SimPacketMessage,
} from './audio/webRadioEngine';
import { downloadAndroidProjectZip } from './data/androidProjectFiles';

type ActiveSection = 'simulator' | 'source' | 'protocol';

const MAX_CLIENTS = 10;
const STORAGE_KEY = 'localcomms_settings_v1';

const CALLSIGNS = [
  'Alpha-01',
  'Bravo-02',
  'Charlie-03',
  'Delta-04',
  'Echo-05',
  'Foxtrot-06',
  'Golf-07',
  'Hotel-08',
  'India-09',
  'Juliet-10',
  'Kilo-11',
];

interface SavedSettings {
  displayName: string;
  hostIp: string;
  port: number;
  role: NetworkRole;
}

function loadSavedSettings(): SavedSettings {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<SavedSettings>;
      return {
        displayName: parsed.displayName || 'Host-Base',
        hostIp: parsed.hostIp || '192.168.43.1',
        port: Number(parsed.port) || 50005,
        role: parsed.role === 'CLIENT' ? 'CLIENT' : 'HOST',
      };
    }
  } catch {
    // ignore storage errors
  }
  return {
    displayName: 'Host-Base',
    hostIp: '192.168.43.1',
    port: 50005,
    role: 'HOST',
  };
}

function nowTimeLabel(): string {
  const d = new Date();
  return d.toTimeString().slice(0, 8);
}

export default function App() {
  const initial = loadSavedSettings();
  const tabIdRef = useRef(`tab_${Math.random().toString(36).slice(2, 8)}`);
  const bcRef = useRef<BroadcastChannel | null>(null);
  const peerStopRef = useRef<(() => void) | null>(null);

  const [section, setSection] = useState<ActiveSection>('simulator');
  const [downloadingZip, setDownloadingZip] = useState(false);
  const [micPermission, setMicPermission] = useState<MicPermissionState>('prompt');

  const [isRadioOn, setIsRadioOn] = useState(false);
  const [isSessionActive, setIsSessionActive] = useState(false);
  const [role, setRole] = useState<NetworkRole>(initial.role);
  const [localIp, setLocalIp] = useState('192.168.43.1');
  const [targetHostIp, setTargetHostIp] = useState(initial.hostIp);
  const [port, setPort] = useState(initial.port);
  const [displayName, setDisplayName] = useState(initial.displayName);

  const [isTransmitting, setIsTransmitting] = useState(false);
  const [activeSpeaker, setActiveSpeaker] = useState<string | null>(null);
  const [audioLevel, setAudioLevel] = useState(0);
  const [isMinimized, setIsMinimized] = useState(false);
  const [isIgnoringBatteryOpt, setIsIgnoringBatteryOpt] = useState(false);
  const [isRoomFull, setIsRoomFull] = useState(false);
  const [roomFullMessage, setRoomFullMessage] = useState<string | null>(null);

  const [remotePeers, setRemotePeers] = useState<SimPeer[]>([]);
  const [virtualPeers, setVirtualPeers] = useState<SimPeer[]>([
    {
      id: 'vp-1',
      name: 'Alpha-01',
      ipAddress: '192.168.43.101',
      port: 50005,
      isRadioOn: true,
      isSimulated: true,
    },
    {
      id: 'vp-2',
      name: 'Bravo-02',
      ipAddress: '192.168.43.102',
      port: 50005,
      isRadioOn: true,
      isSimulated: true,
    },
  ]);

  const [packetLogs, setPacketLogs] = useState<PacketLogEntry[]>([]);

  const pushLog = useCallback(
    (
      direction: PacketLogEntry['direction'],
      type: PacketLogEntry['type'],
      peer: string,
      detail: string
    ) => {
      setPacketLogs((prev) => [
        {
          id: `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
          time: nowTimeLabel(),
          direction,
          type,
          peer,
          detail,
        },
        ...prev.slice(0, 59),
      ]);
    },
    []
  );

  const persistSettings = useCallback((next: SavedSettings) => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
    } catch {
      // ignore
    }
  }, []);

  const activeConnectedPeers: SimPeer[] = [
    ...virtualPeers.map((p) => ({ ...p, port })),
    ...remotePeers,
  ].slice(0, MAX_CLIENTS);

  const networkClientCount = activeConnectedPeers.length;

  // BroadcastChannel bridge so two browser tabs behave like Host & Client over local Wi-Fi
  useEffect(() => {
    if (typeof BroadcastChannel === 'undefined') return;
    const bc = new BroadcastChannel('localcomms_udp_sim');
    bcRef.current = bc;

    bc.onmessage = (ev: MessageEvent<SimPacketMessage>) => {
      const msg = ev.data;
      if (!msg || msg.senderId === tabIdRef.current) return;
      if (!isSessionActive) return;

      if (msg.type === 'JOIN' && role === 'HOST' && msg.port === port) {
        setRemotePeers((prev) => {
          const exists = prev.some((p) => p.id === msg.senderId);
          const totalUsed = virtualPeers.length + prev.length;
          if (!exists && totalUsed >= MAX_CLIENTS) {
            pushLog('TX', 'ROOM_FULL', msg.senderName, 'Rejected 11th client (10/10 full)');
            return prev;
          }
          const updated: SimPeer = {
            id: msg.senderId,
            name: msg.senderName,
            ipAddress: '192.168.43.200',
            port: msg.port,
            isRadioOn: Boolean(msg.radioOn),
          };
          const next = exists
            ? prev.map((p) => (p.id === msg.senderId ? updated : p))
            : [...prev, updated];
          pushLog(
            'TX',
            exists ? 'PEER_COUNT' : 'JOIN_ACK',
            msg.senderName,
            `${virtualPeers.length + next.length}/10`
          );
          return next;
        });
      } else if (msg.type === 'LEAVE' && role === 'HOST') {
        setRemotePeers((prev) => prev.filter((p) => p.id !== msg.senderId));
        pushLog('RX', 'LEAVE', msg.senderName, 'Client disconnected');
      } else if (msg.type === 'TALK_START') {
        setActiveSpeaker(msg.senderName);
        pushLog('RX', 'TALK_START', msg.senderName, 'Channel lock acquired');
      } else if (msg.type === 'TALK_END') {
        setActiveSpeaker((cur) => (cur === msg.senderName ? null : cur));
        setAudioLevel(0);
        pushLog('RX', 'TALK_END', msg.senderName, 'Channel lock released');
      } else if (msg.type === 'AUDIO' && msg.pcmBase64) {
        setActiveSpeaker(msg.senderName);
        if (isRadioOn && !isTransmitting) {
          const lvl = webRadioEngine.playIncomingPcm16(msg.pcmBase64);
          setAudioLevel(lvl);
        }
      }
    };

    return () => {
      bc.close();
      bcRef.current = null;
    };
  }, [isRadioOn, isSessionActive, isTransmitting, port, pushLog, role, virtualPeers.length]);

  // Client 3-second HEARTBEAT loop
  useEffect(() => {
    if (!isSessionActive || role !== 'CLIENT') return;
    const sendHeartbeat = () => {
      bcRef.current?.postMessage({
        channel: 'localcomms_udp_sim',
        senderId: tabIdRef.current,
        senderName: displayName,
        role,
        hostIp: targetHostIp,
        port,
        type: 'JOIN',
        radioOn: isRadioOn,
        timestamp: Date.now(),
      } satisfies SimPacketMessage);
      pushLog('TX', 'HEARTBEAT', targetHostIp, `${displayName}:${String(isRadioOn)}`);
    };
    sendHeartbeat();
    const timer = window.setInterval(sendHeartbeat, 3000);
    return () => window.clearInterval(timer);
  }, [displayName, isRadioOn, isSessionActive, port, pushLog, role, targetHostIp]);

  const handleRequestMic = useCallback(async () => {
    const res = await webRadioEngine.requestMicrophone();
    setMicPermission(res);
  }, []);

  const handleToggleRadio = useCallback(
    (next: boolean) => {
      setIsRadioOn(next);
      if (next) {
        if (!isSessionActive) {
          setIsSessionActive(true);
          pushLog(
            'TX',
            'JOIN',
            role === 'HOST' ? `${localIp}:${port}` : `${targetHostIp}:${port}`,
            role === 'HOST'
              ? `Hosting ${networkClientCount}/${MAX_CLIENTS}`
              : 'Client session active'
          );
        }
        if (micPermission === 'prompt') {
          void handleRequestMic();
        }
      } else {
        setIsTransmitting(false);
        setIsSessionActive(false);
        webRadioEngine.stopCapture();
        setAudioLevel(0);
        if (activeSpeaker === displayName) {
          setActiveSpeaker(null);
        }
        pushLog('TX', 'LEAVE', displayName, 'Radio OFF · Foreground service stopped');
      }
    },
    [
      activeSpeaker,
      displayName,
      handleRequestMic,
      isSessionActive,
      localIp,
      micPermission,
      networkClientCount,
      port,
      pushLog,
      role,
      targetHostIp,
    ]
  );

  const handleStartPtt = useCallback(() => {
    if (!isRadioOn || !isSessionActive) return;
    if (activeSpeaker !== null && activeSpeaker !== displayName) return;

    setIsTransmitting(true);
    setActiveSpeaker(displayName);
    webRadioEngine.playKeyUpChirp();

    bcRef.current?.postMessage({
      channel: 'localcomms_udp_sim',
      senderId: tabIdRef.current,
      senderName: displayName,
      role,
      hostIp: targetHostIp,
      port,
      type: 'TALK_START',
      timestamp: Date.now(),
    } satisfies SimPacketMessage);

    pushLog('TX', 'TALK_START', displayName, `Acquired channel lock on :${port}`);
    if (role === 'HOST') {
      const listeningCount = activeConnectedPeers.filter((p) => p.isRadioOn).length;
      pushLog('RELAY', 'AUDIO', displayName, `1-to-${listeningCount} non-blocking UDP broadcast`);
    }

    let frameCounter = 0;
    void webRadioEngine.startCapture((pcmBase64, lvl) => {
      setAudioLevel(lvl);
      bcRef.current?.postMessage({
        channel: 'localcomms_udp_sim',
        senderId: tabIdRef.current,
        senderName: displayName,
        role,
        hostIp: targetHostIp,
        port,
        type: 'AUDIO',
        pcmBase64,
        timestamp: Date.now(),
      } satisfies SimPacketMessage);

      frameCounter++;
      if (frameCounter % 12 === 1) {
        pushLog('TX', 'AUDIO', displayName, '16kHz PCM16 frame (1280 B)');
      }
    });
  }, [
    activeConnectedPeers,
    activeSpeaker,
    displayName,
    isRadioOn,
    isSessionActive,
    port,
    pushLog,
    role,
    targetHostIp,
  ]);

  const handleStopPtt = useCallback(() => {
    if (!isTransmitting) return;
    setIsTransmitting(false);
    webRadioEngine.stopCapture();
    webRadioEngine.playRogerBeep();
    setAudioLevel(0);
    setActiveSpeaker((cur) => (cur === displayName ? null : cur));

    bcRef.current?.postMessage({
      channel: 'localcomms_udp_sim',
      senderId: tabIdRef.current,
      senderName: displayName,
      role,
      hostIp: targetHostIp,
      port,
      type: 'TALK_END',
      timestamp: Date.now(),
    } satisfies SimPacketMessage);

    pushLog('TX', 'TALK_END', displayName, 'Released channel lock');
  }, [displayName, isTransmitting, port, pushLog, role, targetHostIp]);

  // Keyboard Spacebar shortcut for tactile PTT hold
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.code !== 'Space' || e.repeat) return;
      const tag = (e.target as HTMLElement | null)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'BUTTON') return;
      if (section !== 'simulator') return;
      e.preventDefault();
      handleStartPtt();
    };
    const onKeyUp = (e: KeyboardEvent) => {
      if (e.code !== 'Space') return;
      const tag = (e.target as HTMLElement | null)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA') return;
      if (isTransmitting) {
        e.preventDefault();
        handleStopPtt();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    window.addEventListener('keyup', onKeyUp);
    return () => {
      window.removeEventListener('keydown', onKeyDown);
      window.removeEventListener('keyup', onKeyUp);
    };
  }, [handleStartPtt, handleStopPtt, isTransmitting, section]);

  const handleStartHosting = (nextPort: number, nextName: String) => {
    const cleanName = String(nextName).trim() || 'Host-Base';
    setRole('HOST');
    setPort(nextPort);
    setDisplayName(cleanName);
    setIsSessionActive(true);
    setIsRadioOn(true);
    persistSettings({ displayName: cleanName, hostIp: targetHostIp, port: nextPort, role: 'HOST' });
    pushLog('TX', 'PEER_COUNT', cleanName, `${networkClientCount}/${MAX_CLIENTS} clients active`);
  };

  const handleStopSession = () => {
    if (role === 'CLIENT') {
      bcRef.current?.postMessage({
        channel: 'localcomms_udp_sim',
        senderId: tabIdRef.current,
        senderName: displayName,
        role,
        hostIp: targetHostIp,
        port,
        type: 'LEAVE',
        timestamp: Date.now(),
      } satisfies SimPacketMessage);
      pushLog('TX', 'LEAVE', targetHostIp, 'Disconnected from host');
    } else {
      pushLog('TX', 'LEAVE', localIp, 'Stopped hosting');
    }
    setIsSessionActive(false);
    setIsRadioOn(false);
    setIsTransmitting(false);
    setActiveSpeaker(null);
    webRadioEngine.stopCapture();
  };

  const handleSaveAndConnect = (nextName: string, nextHostIp: string, nextPort: number) => {
    const cleanName = nextName.trim() || 'Client-01';
    const cleanIp = nextHostIp.trim() || '192.168.43.1';
    if (networkClientCount >= MAX_CLIENTS) {
      setIsRoomFull(true);
      setRoomFullMessage('Network Full: Maximum 10 client devices connected');
      pushLog('RX', 'ROOM_FULL', cleanIp, '10/10 client slots occupied');
      return;
    }
    setRole('CLIENT');
    setDisplayName(cleanName);
    setTargetHostIp(cleanIp);
    setPort(nextPort);
    setIsSessionActive(true);
    setIsRadioOn(true);
    persistSettings({ displayName: cleanName, hostIp: cleanIp, port: nextPort, role: 'CLIENT' });
    pushLog('RX', 'JOIN_ACK', cleanIp, `${networkClientCount}/${MAX_CLIENTS}`);
  };

  const handleToggleVirtualPeer = (peerId: string) => {
    setVirtualPeers((prev) =>
      prev.map((p) => {
        if (p.id !== peerId) return p;
        const nextOn = !p.isRadioOn;
        pushLog(
          'RX',
          'HEARTBEAT',
          p.name,
          `${p.name}:${String(nextOn)}`
        );
        return { ...p, isRadioOn: nextOn };
      })
    );
  };

  const handleAddSimulatedClient = () => {
    if (networkClientCount >= MAX_CLIENTS) {
      setIsRoomFull(true);
      setRoomFullMessage('Network Full: Maximum 10 client devices connected');
      pushLog('RX', 'ROOM_FULL', 'Kilo-11', 'Rejected: 10 / 10 slots full');
      return;
    }
    const nextIdx = virtualPeers.length + 1;
    const newPeer: SimPeer = {
      id: `vp-${Date.now()}`,
      name: CALLSIGNS[nextIdx - 1] ?? `Unit-${String(nextIdx).padStart(2, '0')}`,
      ipAddress: `192.168.43.${100 + nextIdx}`,
      port,
      isRadioOn: true,
      isSimulated: true,
    };
    const nextTotal = networkClientCount + 1;
    setVirtualPeers((prev) => [...prev, newPeer]);
    pushLog('RX', 'JOIN', newPeer.name, `${newPeer.ipAddress}:${port}`);
    pushLog('TX', 'JOIN_ACK', newPeer.name, `JOIN_ACK:${nextTotal}/10`);
    pushLog('TX', 'PEER_COUNT', 'Broadcast', `PEER_COUNT:${nextTotal}/10`);
  };

  const handleFillTenClients = () => {
    const needed = MAX_CLIENTS - remotePeers.length;
    const filled: SimPeer[] = Array.from({ length: Math.max(0, needed) }, (_, i) => ({
      id: `vp-${i + 1}`,
      name: CALLSIGNS[i] ?? `Unit-${String(i + 1).padStart(2, '0')}`,
      ipAddress: `192.168.43.${101 + i}`,
      port,
      isRadioOn: true,
      isSimulated: true,
    }));
    setVirtualPeers(filled);
    pushLog('TX', 'PEER_COUNT', 'Host', `PEER_COUNT:${MAX_CLIENTS}/10 (All slots filled)`);
  };

  const handleSimulateRoomFullAttempt = () => {
    if (networkClientCount < MAX_CLIENTS) {
      handleFillTenClients();
    }
    setIsRoomFull(true);
    setRoomFullMessage('Network Full: Maximum 10 client devices connected');
    pushLog('RX', 'JOIN', 'Kilo-11 (192.168.43.111)', '11th device attempted connection');
    pushLog('TX', 'ROOM_FULL', 'Kilo-11', 'Network Full: Maximum 10 client devices connected');
  };

  const handleKickClient = (clientId: string) => {
    const target = activeConnectedPeers.find((c) => c.id === clientId);
    setVirtualPeers((prev) => prev.filter((p) => p.id !== clientId));
    setRemotePeers((prev) => prev.filter((p) => p.id !== clientId));
    if (target) {
      if (activeSpeaker === target.name) {
        setActiveSpeaker(null);
        setAudioLevel(0);
      }
      const remaining = Math.max(0, networkClientCount - 1);
      pushLog('TX', 'KICK', target.name, 'Removed by Host');
      pushLog('TX', 'PEER_COUNT', 'Broadcast', `PEER_COUNT:${remaining}/10`);
    }
  };

  const handleSimulatePeerSpeak = (peer: SimPeer) => {
    if (!isSessionActive || activeSpeaker !== null) return;
    setActiveSpeaker(peer.name);
    pushLog('RX', 'TALK_START', peer.name, 'Half-duplex channel locked');

    if (role === 'HOST') {
      const relayTargets = activeConnectedPeers.filter(
        (p) => p.id !== peer.id && p.isRadioOn
      ).length;
      pushLog(
        'RELAY',
        'AUDIO',
        peer.name,
        `Forwarded to ${relayTargets} active clients (excluded sender)`
      );
    }

    if (isRadioOn) {
      peerStopRef.current?.();
      peerStopRef.current = webRadioEngine.playSimulatedPeerBeacon(2400, (lvl) => {
        setAudioLevel(lvl);
      });
    }

    window.setTimeout(() => {
      peerStopRef.current?.();
      peerStopRef.current = null;
      setActiveSpeaker((cur) => (cur === peer.name ? null : cur));
      setAudioLevel(0);
      pushLog('RX', 'TALK_END', peer.name, 'Channel lock released');
    }, 2400);
  };

  const handsetState: HandsetState = {
    isRadioOn,
    isSessionActive,
    role,
    localIp,
    targetHostIp,
    port,
    displayName,
    connectedPeers: activeConnectedPeers,
    networkClientCount,
    maxClients: MAX_CLIENTS,
    isTransmitting,
    activeSpeaker,
    audioLevel,
    micPermission,
    isMinimized,
    isIgnoringBatteryOpt,
    isRoomFull,
    roomFullMessage,
  };

  const handleDownloadZip = async () => {
    setDownloadingZip(true);
    try {
      await downloadAndroidProjectZip();
    } finally {
      setDownloadingZip(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#0B1117] text-slate-100">
      {/* Three-Zone Top Bar Contract */}
      <header className="sticky top-0 z-30 border-b border-[#223040] bg-[#0B1117]/95 backdrop-blur-md">
        <div className="mx-auto flex max-w-7xl items-center justify-between gap-8 px-6 py-3.5">
          {/* Zone 1: Brand Title */}
          <span className="shrink-0 whitespace-nowrap text-lg font-bold tracking-tight text-slate-100">
            LocalComms
          </span>

          {/* Zone 2: Clean Single-Line Nav Links */}
          <nav className="flex items-center gap-6 overflow-x-auto text-sm font-medium">
            <button
              type="button"
              onClick={() => setSection('simulator')}
              className={`shrink-0 whitespace-nowrap border-b-2 py-1 transition-colors ${
                section === 'simulator'
                  ? 'border-emerald-400 text-slate-100'
                  : 'border-transparent text-slate-400 hover:text-slate-200'
              }`}
            >
              Interactive Simulator
            </button>
            <button
              type="button"
              onClick={() => setSection('source')}
              className={`shrink-0 whitespace-nowrap border-b-2 py-1 transition-colors ${
                section === 'source'
                  ? 'border-emerald-400 text-slate-100'
                  : 'border-transparent text-slate-400 hover:text-slate-200'
              }`}
            >
              Android Source
            </button>
            <button
              type="button"
              onClick={() => setSection('protocol')}
              className={`shrink-0 whitespace-nowrap border-b-2 py-1 transition-colors ${
                section === 'protocol'
                  ? 'border-emerald-400 text-slate-100'
                  : 'border-transparent text-slate-400 hover:text-slate-200'
              }`}
            >
              UDP Protocol
            </button>
          </nav>

          {/* Zone 3: Primary CTA */}
          <div className="shrink-0">
            <button
              type="button"
              onClick={() => void handleDownloadZip()}
              disabled={downloadingZip}
              className="inline-flex shrink-0 items-center gap-2 whitespace-nowrap rounded-lg bg-emerald-500 px-4 py-2 text-xs font-bold text-slate-950 transition-colors hover:bg-emerald-400 disabled:opacity-60"
            >
              <Download className="h-3.5 w-3.5" />
              {downloadingZip ? 'Packaging...' : 'Download Android ZIP'}
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-7xl px-6 py-8">
        {section === 'simulator' && (
          <div className="grid items-start gap-10 lg:grid-cols-[400px_minmax(0,1fr)]">
            <AndroidHandsetPreview
              state={handsetState}
              onToggleRadio={handleToggleRadio}
              onStartPtt={handleStartPtt}
              onStopPtt={handleStopPtt}
              onRequestMic={handleRequestMic}
              onStartHosting={handleStartHosting}
              onStopSession={handleStopSession}
              onSaveAndConnect={handleSaveAndConnect}
              onRefreshIp={() =>
                setLocalIp((prev) =>
                  prev === '192.168.43.1' ? '192.168.1.42' : '192.168.43.1'
                )
              }
              onSetMinimized={setIsMinimized}
              onRequestBatteryExemption={() => setIsIgnoringBatteryOpt(true)}
              onKickClient={handleKickClient}
              onDismissRoomFull={() => {
                setIsRoomFull(false);
                setRoomFullMessage(null);
              }}
            />

            <HotspotBench
              state={handsetState}
              virtualPeers={virtualPeers}
              packetLogs={packetLogs}
              onToggleVirtualPeer={handleToggleVirtualPeer}
              onSimulatePeerSpeak={handleSimulatePeerSpeak}
              onAddSimulatedClient={handleAddSimulatedClient}
              onFillTenClients={handleFillTenClients}
              onSimulateRoomFullAttempt={handleSimulateRoomFullAttempt}
              onClearLogs={() => setPacketLogs([])}
              onToggleMinimized={() => setIsMinimized((prev) => !prev)}
              onToggleBatteryOpt={() => setIsIgnoringBatteryOpt((prev) => !prev)}
            />
          </div>
        )}

        {section === 'source' && <SourceExplorer />}
        {section === 'protocol' && <ProtocolArchitecture />}
      </main>
    </div>
  );
}
