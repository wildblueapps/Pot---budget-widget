import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Bell, CalendarClock, Download, Mic, RotateCcw, ShieldCheck } from 'lucide-react';
import {
  AndroidPhoneSimulator,
  type PendingBankPrompt,
  type PhoneScreen,
} from './components/AndroidPhoneSimulator';
import { SourceExplorer } from './components/SourceExplorer';
import { BuildGuide } from './components/BuildGuide';
import { downloadAndroidProjectZip } from './lib/androidProjectFiles';
import {
  calculatePacingSnapshot,
  formatMoney,
  parseBankNotification,
  parseVoiceSpend,
  type ArchivedCycle,
  type ErrorLogEntry,
  type SimulatorSettings,
  type TransactionItem,
  type TransactionSource,
} from './lib/budgetEngine';

type WorkspaceTab = 'preview' | 'source' | 'ci';

const STORAGE_KEY = 'budget_widget_studio_state_v1';

const DEFAULT_SETTINGS: SimulatorSettings = {
  monthlyBudgetCents: 80000,
  currencySymbol: '£',
  paydayRuleType: 'FIXED_DAY',
  paydayDay: 25,
  rolloverMode: 'MOVE_TO_SAVED',
  totalSavedCents: 14250,
  activeRolloverCents: 0,
  quickAddPresetsCents: [350, 500, 1000, 2000],
  widgetOpacity: 0.8,
  accentHex: '#22C55E',
  voiceAutoSave: false,
  notifListenerEnabled: true,
  notifAutoDeduct: false,
  notifDuplicateWindowMinutes: 3,
  monitoredApps: ['Google Wallet', 'Barclays', 'Chase UK', 'Amex'],
  githubRepo: 'owner/budget-widget',
};

const INITIAL_TRANSACTIONS: TransactionItem[] = [
  { id: 105, amountCents: -320, note: 'Coffee', source: 'QUICK_ADD', timestampMillis: Date.now() - 1000 * 60 * 35 },
  { id: 104, amountCents: -1140, note: 'Tesco Express', source: 'NOTIFICATION', timestampMillis: Date.now() - 1000 * 60 * 140 },
  { id: 103, amountCents: -250, note: 'Bus fare', source: 'VOICE', timestampMillis: Date.now() - 1000 * 60 * 320 },
  { id: 102, amountCents: -4250, note: 'Weekly groceries', source: 'MANUAL', timestampMillis: Date.now() - 1000 * 60 * 60 * 22 },
  { id: 101, amountCents: -29800, note: 'Train & Utilities', source: 'MANUAL', timestampMillis: Date.now() - 1000 * 60 * 60 * 70 },
  { id: 100, amountCents: 1200, note: 'Train delay repay', source: 'REFUND', timestampMillis: Date.now() - 1000 * 60 * 60 * 96 },
];

const INITIAL_ARCHIVED: ArchivedCycle[] = [
  {
    cycleKey: '2026-11-25_2026-12-25',
    label: '25 Nov – 25 Dec',
    budgetCapCents: 80000,
    rolloverInCents: 0,
    totalSpentCents: 71450,
    endingBalanceCents: 8550,
    rolloverModeApplied: 'MOVE_TO_SAVED',
  },
  {
    cycleKey: '2026-10-25_2026-11-25',
    label: '25 Oct – 25 Nov',
    budgetCapCents: 80000,
    rolloverInCents: 0,
    totalSpentCents: 74300,
    endingBalanceCents: 5700,
    rolloverModeApplied: 'MOVE_TO_SAVED',
  },
];

const INITIAL_ERRORS: ErrorLogEntry[] = [
  {
    id: 1,
    timestampMillis: Date.now() - 1000 * 60 * 60 * 4,
    tag: 'VoiceSTT',
    message: 'Could not parse spend from: "remember to buy milk"',
    stackTrace: '',
    isFatal: false,
  },
];

interface DupEntry {
  amountCents: number;
  normalized: string;
  pkg: string;
  ts: number;
}

export default function App() {
  const [tab, setTab] = useState<WorkspaceTab>('preview');
  const [phoneScreen, setPhoneScreen] = useState<PhoneScreen>('home');

  const [settings, setSettings] = useState<SimulatorSettings>(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (saved) return { ...DEFAULT_SETTINGS, ...JSON.parse(saved).settings };
    } catch {
      // ignore
    }
    return DEFAULT_SETTINGS;
  });

  const [transactions, setTransactions] = useState<TransactionItem[]>(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (saved) return JSON.parse(saved).transactions ?? INITIAL_TRANSACTIONS;
    } catch {
      // ignore
    }
    return INITIAL_TRANSACTIONS;
  });

  const [archivedCycles, setArchivedCycles] = useState<ArchivedCycle[]>(INITIAL_ARCHIVED);
  const [errorLogs, setErrorLogs] = useState<ErrorLogEntry[]>(INITIAL_ERRORS);
  const [simulatedDay, setSimulatedDay] = useState<number | null>(15);
  const [pendingBankPrompt, setPendingBankPrompt] = useState<PendingBankPrompt | null>(null);
  const [dupStatusMsg, setDupStatusMsg] = useState<string>('');
  const [voiceTestInput, setVoiceTestInput] = useState('six pounds fifty at Greggs');

  const dupRingRef = useRef<DupEntry[]>([]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify({ settings, transactions }));
    } catch {
      // ignore quota errors
    }
  }, [settings, transactions]);

  const snapshot = useMemo(
    () => calculatePacingSnapshot(settings, transactions, simulatedDay),
    [settings, transactions, simulatedDay]
  );

  const handleUpdateSettings = useCallback((patch: Partial<SimulatorSettings>) => {
    setSettings((prev) => ({ ...prev, ...patch }));
  }, []);

  const handleAddTransaction = useCallback(
    (amountCents: number, note: string, source: TransactionSource) => {
      setTransactions((prev) => [
        {
          id: Date.now() + Math.floor(Math.random() * 1000),
          amountCents,
          note,
          source,
          timestampMillis: Date.now(),
        },
        ...prev,
      ]);
    },
    []
  );

  const handleDeleteTransaction = useCallback((id: number) => {
    setTransactions((prev) => prev.filter((t) => t.id !== id));
  }, []);

  const handleUndoLast = useCallback(() => {
    setTransactions((prev) => prev.slice(1));
  }, []);

  const handleSimulatePaydayRollover = () => {
    const ending = snapshot.remainingCents;
    const positiveLeftover = Math.max(0, ending);
    const nextRollover = settings.rolloverMode === 'ROLLOVER_POT' ? positiveLeftover : 0;
    const nextSaved =
      settings.rolloverMode === 'MOVE_TO_SAVED'
        ? settings.totalSavedCents + positiveLeftover
        : settings.totalSavedCents;

    setArchivedCycles((prev) => [
      {
        cycleKey: `sim_${Date.now()}`,
        label: `Archived Cycle (${new Date().toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })})`,
        budgetCapCents: settings.monthlyBudgetCents,
        rolloverInCents: settings.activeRolloverCents,
        totalSpentCents: snapshot.totalSpentCents,
        endingBalanceCents: ending,
        rolloverModeApplied: settings.rolloverMode,
      },
      ...prev,
    ]);

    setSettings((prev) => ({
      ...prev,
      activeRolloverCents: nextRollover,
      totalSavedCents: nextSaved,
    }));
    setTransactions([]);
    setSimulatedDay(1);
  };

  const simulateBankAlert = (sourceApp: string, pkg: string, rawText: string) => {
    const parsed = parseBankNotification(rawText);
    if (!parsed) {
      setDupStatusMsg('Parser ignored message (no currency amount detected).');
      return;
    }

    const now = Date.now();
    const windowMs = settings.notifDuplicateWindowMinutes * 60_000;
    const normalized = rawText.toLowerCase().replace(/\s+/g, ' ').replace(/[^a-z0-9£$€.\s]/g, '').trim();

    dupRingRef.current = dupRingRef.current.filter((e) => now - e.ts <= windowMs);
    const isDuplicate = dupRingRef.current.some((e) => {
      if (e.amountCents !== parsed.amountCents) return false;
      if (e.pkg !== pkg) return true; // cross-app duplicate guard
      return e.normalized === normalized;
    });

    if (isDuplicate) {
      setDupStatusMsg(
        `Duplicate suppressed: ${formatMoney(parsed.amountCents, settings.currencySymbol)} from ${sourceApp} matched an alert within ${settings.notifDuplicateWindowMinutes} min.`
      );
      return;
    }

    dupRingRef.current.push({ amountCents: parsed.amountCents, normalized, pkg, ts: now });
    const signed = parsed.isRefund ? parsed.amountCents : -parsed.amountCents;

    if (settings.notifAutoDeduct) {
      handleAddTransaction(signed, parsed.merchant, parsed.isRefund ? 'REFUND' : 'NOTIFICATION');
      setDupStatusMsg(`Auto-deducted ${formatMoney(signed, settings.currencySymbol, { showPlus: true })} (${parsed.merchant}) from ${sourceApp}.`);
    } else {
      setPendingBankPrompt({
        id: now,
        signedAmountCents: signed,
        merchant: parsed.merchant,
        sourceApp,
      });
      setDupStatusMsg(`Posted confirm notification for ${formatMoney(Math.abs(signed), settings.currencySymbol)} (${parsed.merchant}) from ${sourceApp}.`);
    }
  };

  const voicePreview = useMemo(() => parseVoiceSpend(voiceTestInput), [voiceTestInput]);

  return (
    <div className="min-h-screen bg-[#0A0B0F] text-[#F1F3F9] flex flex-col">
      {/* Top Bar Contract: 3 strict zones */}
      <header className="sticky top-0 z-30 border-b border-[#1E202B] bg-[#0A0B0F]/90 backdrop-blur-md">
        <div className="max-w-7xl mx-auto px-6 h-16 flex items-center justify-between gap-8">
          <a
            href="#top"
            onClick={(e) => {
              e.preventDefault();
              setTab('preview');
            }}
            className="text-base font-bold tracking-tight text-white whitespace-nowrap shrink-0"
          >
            Budget Tracker
          </a>

          <nav className="flex items-center gap-6 text-sm font-medium text-slate-400">
            {(
              [
                ['preview', 'Widget Preview'],
                ['source', 'Android Source'],
                ['ci', 'Build & CI'],
              ] as const
            ).map(([id, label]) => (
              <button
                key={id}
                onClick={() => setTab(id)}
                className={`whitespace-nowrap shrink-0 py-1 border-b-2 transition-colors ${
                  tab === id
                    ? 'border-emerald-500 text-white'
                    : 'border-transparent hover:text-slate-200'
                }`}
              >
                {label}
              </button>
            ))}
          </nav>

          <div className="shrink-0">
            <button
              onClick={() => downloadAndroidProjectZip()}
              className="px-4 py-2 rounded-lg bg-emerald-500 hover:bg-emerald-400 text-slate-950 text-xs font-semibold transition-colors inline-flex items-center gap-2 whitespace-nowrap shrink-0"
            >
              <Download className="w-3.5 h-3.5" />
              Download Android ZIP
            </button>
          </div>
        </div>
      </header>

      {/* Main Content */}
      <main className="flex-1 max-w-7xl w-full mx-auto px-6 py-8">
        {tab === 'preview' && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 items-start">
            {/* Left Focal Column: Interactive Android Widget & App Simulator */}
            <div className="lg:col-span-5 flex flex-col items-center">
              <AndroidPhoneSimulator
                screen={phoneScreen}
                onScreenChange={setPhoneScreen}
                settings={settings}
                onUpdateSettings={handleUpdateSettings}
                snapshot={snapshot}
                transactions={transactions}
                archivedCycles={archivedCycles}
                errorLogs={errorLogs}
                pendingBankPrompt={pendingBankPrompt}
                onConfirmBankPrompt={() => {
                  if (!pendingBankPrompt) return;
                  handleAddTransaction(
                    pendingBankPrompt.signedAmountCents,
                    pendingBankPrompt.merchant,
                    pendingBankPrompt.signedAmountCents > 0 ? 'REFUND' : 'NOTIFICATION'
                  );
                  setPendingBankPrompt(null);
                }}
                onIgnoreBankPrompt={() => setPendingBankPrompt(null)}
                onAddTransaction={handleAddTransaction}
                onDeleteTransaction={handleDeleteTransaction}
                onUndoLast={handleUndoLast}
                onClearErrorLogs={() => setErrorLogs([])}
              />
            </div>

            {/* Right Column: Live Logic & Parser Testbench */}
            <div className="lg:col-span-7 space-y-6">
              <div>
                <h1 className="text-2xl sm:text-3xl font-bold text-white tracking-tight text-balance">
                  Minimal Android Home Screen Budget Widget
                </h1>
                <p className="mt-2 text-sm text-slate-400 leading-relaxed max-w-2xl">
                  Interactive preview of the native Kotlin, Jetpack Compose, Room, and RemoteViews Android project. Tap quick-add chips, launch the floating numpad or voice dictation overlay, or test the pacing math and duplicate guard below.
                </p>
                <div className="mt-3 flex flex-wrap items-center gap-2 text-xs text-slate-400">
                  <span>Kotlin 2.0 + Compose</span>
                  <span aria-hidden="true">·</span>
                  <span>minSdk 26 / targetSdk 35</span>
                  <span aria-hidden="true">·</span>
                  <span>Room + DataStore</span>
                  <span aria-hidden="true">·</span>
                  <span>Offline-First APK</span>
                </div>
              </div>

              {/* 1. Pacing & Lazy Rollover Simulator */}
              <section className="border border-[#232634] bg-[#12131A] rounded-2xl p-5 space-y-4">
                <div className="flex items-center justify-between gap-4">
                  <div className="flex items-center gap-2">
                    <CalendarClock className="w-4 h-4 text-emerald-400" />
                    <h2 className="text-sm font-semibold text-white">Payday Pacing & Rollover Simulator</h2>
                  </div>
                  <button
                    onClick={handleSimulatePaydayRollover}
                    className="px-3 py-1.5 rounded-lg border border-[#2B2E3D] text-xs font-medium text-slate-200 hover:bg-white/[0.06] transition-colors inline-flex items-center gap-1.5 whitespace-nowrap"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                    Trigger Payday Rollover
                  </button>
                </div>

                <div className="space-y-2">
                  <div className="flex items-center justify-between text-xs">
                    <span className="text-slate-400">
                      Simulated cycle day: <strong className="text-white tabular-nums">Day {snapshot.daysElapsed} of {snapshot.totalDays}</strong>
                    </span>
                    <span className="text-slate-400 tabular-nums">
                      Pace {Math.round(snapshot.paceFraction * 100)}% vs Spend {Math.round(snapshot.spendFraction * 100)}%
                    </span>
                  </div>
                  <input
                    type="range"
                    min={1}
                    max={snapshot.totalDays}
                    value={snapshot.daysElapsed}
                    onChange={(e) => setSimulatedDay(Number(e.target.value))}
                    className="w-full accent-emerald-500"
                  />
                </div>

                <div className="grid grid-cols-3 gap-4 pt-2 border-t border-[#232634] text-xs">
                  <div>
                    <p className="text-slate-400">Daily Safe</p>
                    <p className="mt-0.5 text-sm font-bold text-white tabular-nums">
                      {formatMoney(snapshot.dailySafeCents, settings.currencySymbol)}
                    </p>
                  </div>
                  <div>
                    <p className="text-slate-400">Pacing Status</p>
                    <p
                      className={`mt-0.5 text-sm font-bold ${
                        snapshot.status === 'ON_TRACK'
                          ? 'text-emerald-400'
                          : snapshot.status === 'CAUTION'
                            ? 'text-amber-400'
                            : 'text-red-400'
                      }`}
                    >
                      {snapshot.statusLabel}
                    </p>
                  </div>
                  <div>
                    <p className="text-slate-400">Total Saved Pot</p>
                    <p className="mt-0.5 text-sm font-bold text-emerald-400 tabular-nums">
                      {formatMoney(settings.totalSavedCents, settings.currencySymbol)}
                    </p>
                  </div>
                </div>
              </section>

              {/* 2. UK Voice Spend Parser Tester */}
              <section className="border border-[#232634] bg-[#12131A] rounded-2xl p-5 space-y-3.5">
                <div className="flex items-center gap-2">
                  <Mic className="w-4 h-4 text-emerald-400" />
                  <h2 className="text-sm font-semibold text-white">Offline UK Voice Parser</h2>
                </div>
                <div className="flex gap-2">
                  <input
                    type="text"
                    value={voiceTestInput}
                    onChange={(e) => setVoiceTestInput(e.target.value)}
                    placeholder="Try 'Coffee three twenty' or '5 quid petrol'"
                    className="flex-1 bg-[#0A0B0F] border border-[#262938] rounded-xl px-3.5 py-2 text-xs text-white focus:outline-none focus:border-emerald-500/60"
                  />
                  <button
                    disabled={!voicePreview}
                    onClick={() => {
                      if (!voicePreview) return;
                      const signed = voicePreview.isRefund ? voicePreview.amountCents : -voicePreview.amountCents;
                      handleAddTransaction(signed, voicePreview.note, voicePreview.isRefund ? 'REFUND' : 'VOICE');
                    }}
                    className="px-4 py-2 rounded-xl bg-emerald-500 disabled:opacity-40 text-slate-950 text-xs font-semibold hover:bg-emerald-400 transition-colors whitespace-nowrap"
                  >
                    Log to Widget
                  </button>
                </div>
                <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                  <span className={voicePreview ? 'text-emerald-400 font-medium tabular-nums' : 'text-slate-500'}>
                    {voicePreview
                      ? `Parsed: ${formatMoney(voicePreview.isRefund ? voicePreview.amountCents : -voicePreview.amountCents, settings.currencySymbol, { showPlus: true })} · Note: "${voicePreview.note}"`
                      : 'No amount recognized.'}
                  </span>
                  <div className="flex flex-wrap gap-1.5">
                    {['Coffee three twenty', '5 quid petrol', '99p drink', 'refund £12.50 train'].map((ex) => (
                      <button
                        key={ex}
                        onClick={() => setVoiceTestInput(ex)}
                        className="px-2 py-1 rounded-md bg-[#1A1C26] hover:bg-[#242736] text-[11px] text-slate-300 transition-colors"
                      >
                        {ex}
                      </button>
                    ))}
                  </div>
                </div>
              </section>

              {/* 3. Bank Notification Listener & Cross-App 3-Min Duplicate Guard */}
              <section className="border border-[#232634] bg-[#12131A] rounded-2xl p-5 space-y-3.5">
                <div className="flex items-center justify-between gap-4">
                  <div className="flex items-center gap-2">
                    <ShieldCheck className="w-4 h-4 text-emerald-400" />
                    <h2 className="text-sm font-semibold text-white">Bank Notification & Cross-App Duplicate Guard</h2>
                  </div>
                  <span className="text-xs text-slate-400 tabular-nums">
                    {settings.notifDuplicateWindowMinutes}-min window
                  </span>
                </div>
                <p className="text-xs text-slate-400 leading-relaxed">
                  Fire Google Wallet first and then Barclays for the same tap-to-pay purchase: the first prompts to deduct on the phone preview, while the second is automatically suppressed as a cross-app duplicate.
                </p>
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                  <button
                    onClick={() => {
                      setPhoneScreen('home');
                      simulateBankAlert(
                        'Google Wallet',
                        'com.google.android.apps.walletnfcrel',
                        'Tesco Express • £4.50'
                      );
                    }}
                    className="px-3 py-2.5 rounded-xl bg-[#1A1C26] hover:bg-[#232636] border border-[#2B2E3D] text-left transition-colors"
                  >
                    <div className="flex items-center gap-1.5 text-xs font-semibold text-white">
                      <Bell className="w-3.5 h-3.5 text-emerald-400" />
                      Google Wallet
                    </div>
                    <p className="text-[11px] text-slate-400 mt-0.5 tabular-nums">Tesco Express · £4.50</p>
                  </button>

                  <button
                    onClick={() => {
                      setPhoneScreen('home');
                      simulateBankAlert(
                        'Barclays',
                        'com.barclays.android.barclaysmobilebanking',
                        'You spent £4.50 at Tesco Express'
                      );
                    }}
                    className="px-3 py-2.5 rounded-xl bg-[#1A1C26] hover:bg-[#232636] border border-[#2B2E3D] text-left transition-colors"
                  >
                    <div className="flex items-center gap-1.5 text-xs font-semibold text-white">
                      <Bell className="w-3.5 h-3.5 text-amber-400" />
                      Barclays (Same £4.50)
                    </div>
                    <p className="text-[11px] text-slate-400 mt-0.5 tabular-nums">Suppressed if duplicate</p>
                  </button>

                  <button
                    onClick={() => {
                      setPhoneScreen('home');
                      simulateBankAlert(
                        'Barclays',
                        'com.barclays.android.barclaysmobilebanking',
                        'You spent £4.50 at Pret A Manger'
                      );
                    }}
                    className="px-3 py-2.5 rounded-xl bg-[#1A1C26] hover:bg-[#232636] border border-[#2B2E3D] text-left transition-colors"
                  >
                    <div className="flex items-center gap-1.5 text-xs font-semibold text-white">
                      <Bell className="w-3.5 h-3.5 text-cyan-400" />
                      Barclays (New Shop)
                    </div>
                    <p className="text-[11px] text-slate-400 mt-0.5 tabular-nums">Pret · £4.50 (allowed)</p>
                  </button>
                </div>

                {dupStatusMsg && (
                  <p className="text-xs text-slate-300 bg-[#0A0B0F] border border-[#232634] rounded-xl px-3.5 py-2.5">
                    {dupStatusMsg}
                  </p>
                )}
              </section>
            </div>
          </div>
        )}

        {tab === 'source' && <SourceExplorer />}
        {tab === 'ci' && <BuildGuide />}
      </main>
    </div>
  );
}
