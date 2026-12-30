import { useEffect, useState } from 'react';
import {
  ArrowLeft,
  Bell,
  Bolt,
  Bug,
  Check,
  Copy,
  Delete,
  Edit3,
  Mic,
  PiggyBank,
  RotateCcw,
  Settings as SettingsIcon,
  Trash2,
  Undo2,
  X,
} from 'lucide-react';
import { PacingBarCanvas } from './PacingBarCanvas';
import {
  formatMoney,
  parseBankNotification,
  parseVoiceSpend,
  type ArchivedCycle,
  type ErrorLogEntry,
  type PacingSnapshot,
  type PaydayRuleType,
  type RolloverMode,
  type SimulatorSettings,
  type TransactionItem,
  type TransactionSource,
} from '../lib/budgetEngine';

export type PhoneScreen = 'home' | 'log' | 'settings' | 'logs';

export interface PendingBankPrompt {
  id: number;
  signedAmountCents: number;
  merchant: string;
  sourceApp: string;
}

interface AndroidPhoneSimulatorProps {
  screen: PhoneScreen;
  onScreenChange: (screen: PhoneScreen) => void;
  settings: SimulatorSettings;
  onUpdateSettings: (patch: Partial<SimulatorSettings>) => void;
  snapshot: PacingSnapshot;
  transactions: TransactionItem[];
  archivedCycles: ArchivedCycle[];
  errorLogs: ErrorLogEntry[];
  pendingBankPrompt: PendingBankPrompt | null;
  onConfirmBankPrompt: () => void;
  onIgnoreBankPrompt: () => void;
  onAddTransaction: (amountCents: number, note: string, source: TransactionSource) => void;
  onDeleteTransaction: (id: number) => void;
  onUndoLast: () => void;
  onClearErrorLogs: () => void;
}

const WALLPAPER_URL = '/src/assets/images/dark_wallpaper_glass_1798569598604.jpg';

const ACCENTS = [
  { name: 'Emerald', hex: '#22C55E' },
  { name: 'Indigo', hex: '#6366F1' },
  { name: 'Cyan', hex: '#06B6D4' },
  { name: 'Amber', hex: '#F59E0B' },
  { name: 'Rose', hex: '#F43F5E' },
];

export function AndroidPhoneSimulator({
  screen,
  onScreenChange,
  settings,
  onUpdateSettings,
  snapshot,
  transactions,
  archivedCycles,
  errorLogs,
  pendingBankPrompt,
  onConfirmBankPrompt,
  onIgnoreBankPrompt,
  onAddTransaction,
  onDeleteTransaction,
  onUndoLast,
  onClearErrorLogs,
}: AndroidPhoneSimulatorProps) {
  const [numpadOpen, setNumpadOpen] = useState(false);
  const [numpadRefund, setNumpadRefund] = useState(false);
  const [numpadInput, setNumpadInput] = useState('');
  const [numpadNote, setNumpadNote] = useState('');

  const [voiceOpen, setVoiceOpen] = useState(false);
  const [voiceText, setVoiceText] = useState('');
  const [voiceCountdown, setVoiceCountdown] = useState<number | null>(null);
  const [voicePending, setVoicePending] = useState<ReturnType<typeof parseVoiceSpend>>(null);

  const [logTab, setLogTab] = useState<'current' | 'archived'>('current');
  const [parserSample, setParserSample] = useState('Barclays: You spent £4.50 at Tesco Express');
  const [copiedLogs, setCopiedLogs] = useState(false);
  const [imgFailed, setImgFailed] = useState(false);

  const sym = settings.currencySymbol;
  const latestTx = transactions[0] ?? null;

  // 2-second undo/confirm pill countdown for Voice Overlay
  useEffect(() => {
    if (voiceCountdown === null || !voicePending) return;
    if (voiceCountdown <= 0) {
      const signed = voicePending.isRefund ? voicePending.amountCents : -voicePending.amountCents;
      onAddTransaction(signed, voicePending.note, voicePending.isRefund ? 'REFUND' : 'VOICE');
      setVoicePending(null);
      setVoiceCountdown(null);
      setVoiceText('');
      setVoiceOpen(false);
      return;
    }
    const timer = setTimeout(() => setVoiceCountdown((c) => (c !== null ? c - 1 : null)), 1000);
    return () => clearTimeout(timer);
  }, [voiceCountdown, voicePending, onAddTransaction]);

  const openNumpad = (refund: boolean) => {
    setNumpadRefund(refund);
    setNumpadInput('');
    setNumpadNote('');
    setNumpadOpen(true);
  };

  const handleNumpadKey = (key: string) => {
    if (key === 'DEL') {
      setNumpadInput((prev) => prev.slice(0, -1));
      return;
    }
    if (key === '.') {
      setNumpadInput((prev) => (prev.includes('.') ? prev : prev === '' ? '0.' : `${prev}.`));
      return;
    }
    setNumpadInput((prev) => {
      const dot = prev.indexOf('.');
      if (dot >= 0 && prev.length - dot > 2) return prev;
      if (dot < 0 && prev.length >= 5) return prev;
      return prev === '0' ? key : prev + key;
    });
  };

  const commitNumpad = () => {
    const cents = Math.round((parseFloat(numpadInput) || 0) * 100);
    if (cents <= 0) return;
    const signed = numpadRefund ? cents : -cents;
    onAddTransaction(signed, numpadNote.trim() || (numpadRefund ? 'Refund' : 'Spend'), numpadRefund ? 'REFUND' : 'MANUAL');
    setNumpadOpen(false);
  };

  const triggerVoiceParse = (phrase: string) => {
    const parsed = parseVoiceSpend(phrase);
    if (!parsed) return;
    if (settings.voiceAutoSave) {
      const signed = parsed.isRefund ? parsed.amountCents : -parsed.amountCents;
      onAddTransaction(signed, parsed.note, parsed.isRefund ? 'REFUND' : 'VOICE');
      setVoiceText('');
      setVoiceOpen(false);
    } else {
      setVoicePending(parsed);
      setVoiceCountdown(2);
    }
  };

  const statusPillClasses =
    snapshot.status === 'ON_TRACK'
      ? 'bg-emerald-500/15 border-emerald-500/40 text-emerald-300'
      : snapshot.status === 'CAUTION'
        ? 'bg-amber-500/15 border-amber-500/40 text-amber-200'
        : 'bg-red-500/15 border-red-500/40 text-red-300';

  const parsedSample = parseBankNotification(parserSample);

  return (
    <div className="flex flex-col items-center">
      {/* Screen Switcher Bar */}
      <div className="w-full max-w-[390px] mb-3 flex items-center gap-1 p-1 rounded-xl bg-[#12131A] border border-[#232634]">
        {(
          [
            ['home', 'Home Widget'],
            ['log', 'Log'],
            ['settings', 'Settings'],
            ['logs', 'Errors'],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            onClick={() => onScreenChange(id)}
            className={`flex-1 py-1.5 px-2 text-xs font-medium rounded-lg transition-colors whitespace-nowrap ${
              screen === id
                ? 'bg-[#222534] text-white'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {/* Android Viewport Canvas */}
      <div className="relative w-full max-w-[390px] h-[720px] rounded-[34px] border border-[#2B2E3D] overflow-hidden bg-[#0D0E12] shadow-2xl flex flex-col">
        {/* Wallpaper Background for Home Screen */}
        {screen === 'home' && (
          <div className="absolute inset-0 pointer-events-none">
            {!imgFailed ? (
              <img
                src={WALLPAPER_URL}
                alt="Dark obsidian smartphone wallpaper"
                referrerPolicy="no-referrer"
                onError={() => setImgFailed(true)}
                className="w-full h-full object-cover"
              />
            ) : (
              <div className="w-full h-full bg-gradient-to-br from-[#131722] via-[#0B0D14] to-[#1A1625]" />
            )}
            <div className="absolute inset-0 bg-gradient-to-b from-black/35 via-transparent to-black/55" />
          </div>
        )}

        {/* Android Status Bar */}
        <div className="relative z-10 px-6 pt-3 pb-2 flex items-center justify-between text-[11px] font-medium text-white/85 tabular-nums">
          <span>09:41</span>
          <div className="flex items-center gap-2 text-white/75">
            <span>5G</span>
            <span>94%</span>
          </div>
        </div>

        {/* Simulated Android Bank Confirm Notification Banner */}
        {pendingBankPrompt && (
          <div className="relative z-30 mx-3 mb-2 rounded-2xl bg-[#181A24]/95 border border-white/15 p-3 shadow-xl backdrop-blur-md">
            <div className="flex items-start justify-between gap-2">
              <div className="flex items-center gap-2">
                <Bell className="w-4 h-4 text-emerald-400 shrink-0" />
                <div>
                  <p className="text-xs font-semibold text-white">
                    {pendingBankPrompt.signedAmountCents > 0 ? 'Add refund' : 'Deduct'}{' '}
                    {formatMoney(Math.abs(pendingBankPrompt.signedAmountCents), sym)} ({pendingBankPrompt.merchant})?
                  </p>
                  <p className="text-[11px] text-slate-400">
                    Captured via {pendingBankPrompt.sourceApp} · Confirm to update pot
                  </p>
                </div>
              </div>
            </div>
            <div className="mt-2.5 flex items-center gap-2">
              <button
                onClick={onConfirmBankPrompt}
                className="flex-1 py-1.5 rounded-lg bg-emerald-500 text-slate-950 text-xs font-semibold hover:bg-emerald-400 transition-colors"
              >
                {pendingBankPrompt.signedAmountCents > 0 ? 'Add' : 'Deduct'}
              </button>
              <button
                onClick={onIgnoreBankPrompt}
                className="flex-1 py-1.5 rounded-lg bg-white/10 text-slate-200 text-xs font-medium hover:bg-white/15 transition-colors"
              >
                Ignore
              </button>
            </div>
          </div>
        )}

        {/* SCREEN 1: HOME SCREEN WITH 4x4 DARK TRANSLUCENT GLASS WIDGET */}
        {screen === 'home' && (
          <div className="relative z-10 flex-1 px-4 pt-3 pb-6 flex flex-col justify-between">
            {/* 4x4 Dark Translucent Glass Widget */}
            <div
              className="rounded-[24px] p-4 border border-white/20 shadow-2xl transition-colors"
              style={{
                backgroundColor: `rgba(20, 20, 26, ${settings.widgetOpacity})`,
              }}
            >
              {/* 1. Header */}
              <div className="flex items-center justify-between">
                <span className="text-[12px] font-semibold text-white/75 tracking-tight">
                  Budget Tracker · Monthly Pot
                </span>
                <button
                  onClick={() => onScreenChange('settings')}
                  aria-label="Open Settings"
                  className="w-8 h-8 -mr-1.5 rounded-lg flex items-center justify-center text-white/70 hover:text-white hover:bg-white/10 transition-colors"
                >
                  <SettingsIcon className="w-4 h-4" />
                </button>
              </div>

              {/* 2. Primary Balance */}
              <button
                onClick={() => onScreenChange('log')}
                className="w-full text-left mt-1 group focus:outline-none"
                title="Tap to view Transaction Log"
              >
                <div className="text-[34px] leading-none font-bold text-white tracking-tight tabular-nums group-hover:text-emerald-200 transition-colors">
                  {formatMoney(snapshot.remainingCents, sym)}
                </div>
                <div className="text-[12px] text-white/60 mt-1 tabular-nums">
                  left of {formatMoney(snapshot.totalAvailablePotCents, sym, { compactWhole: true })}{' '}
                  {settings.rolloverMode === 'ROLLOVER_POT' && settings.activeRolloverCents > 0
                    ? 'pot (incl. rollover)'
                    : 'budget'}
                </div>
              </button>

              {/* 3. Daily Safe-to-Spend Pill */}
              <div className="mt-2.5">
                <span
                  className={`inline-flex items-center px-2.5 py-1 rounded-full border text-[11px] font-semibold tabular-nums ${statusPillClasses}`}
                >
                  {formatMoney(snapshot.dailySafeCents, sym)} / day safe to spend
                </span>
              </div>

              {/* 4. Pacing Progress Bar with Pace Marker */}
              <div className="mt-3">
                <PacingBarCanvas
                  spendFraction={snapshot.spendFraction}
                  paceFraction={snapshot.paceFraction}
                  status={snapshot.status}
                />
                <p className="mt-1 text-[11px] text-white/65 truncate tabular-nums">
                  Day {snapshot.daysElapsed} of {snapshot.totalDays} · {snapshot.daysLeft}{' '}
                  {snapshot.daysLeft === 1 ? 'day' : 'days'} until payday ({snapshot.nextPaydayLabel}) ·{' '}
                  {snapshot.statusLabel}
                </p>
              </div>

              {/* 5. Quick-Add Row */}
              <div className="mt-3 grid grid-cols-5 gap-1.5">
                {settings.quickAddPresetsCents.map((cents, idx) => (
                  <button
                    key={idx}
                    onClick={() => onAddTransaction(-cents, 'Quick spend', 'QUICK_ADD')}
                    className="h-9 rounded-xl bg-white/10 hover:bg-white/20 active:scale-95 border border-white/15 text-[11px] font-semibold text-white tabular-nums transition-all whitespace-nowrap"
                  >
                    -{formatMoney(cents, sym, { compactWhole: true })}
                  </button>
                ))}
                <button
                  onClick={() => openNumpad(true)}
                  className="h-9 rounded-xl bg-emerald-500/15 hover:bg-emerald-500/25 active:scale-95 border border-emerald-500/35 text-[11px] font-semibold text-emerald-300 transition-all whitespace-nowrap"
                >
                  + Ref
                </button>
              </div>

              {/* 6. Instant Input Row */}
              <div className="mt-2.5 flex items-center gap-1.5">
                <div className="flex-[1.3] h-10 rounded-[14px] bg-white/[0.08] border border-white/15 pl-2.5 pr-1 flex items-center justify-between gap-1">
                  <button
                    onClick={() => openNumpad(false)}
                    className="text-[12.5px] font-semibold text-white/80 tabular-nums hover:text-white truncate"
                  >
                    {sym}0.00
                  </button>
                  <div className="flex items-center gap-1 shrink-0">
                    <button
                      onClick={() => openNumpad(false)}
                      aria-label="Log spend"
                      className="w-7 h-7 rounded-lg bg-white/10 hover:bg-white/20 text-white text-sm font-bold flex items-center justify-center"
                    >
                      −
                    </button>
                    <button
                      onClick={() => openNumpad(true)}
                      aria-label="Log refund"
                      className="w-7 h-7 rounded-lg bg-emerald-500/20 hover:bg-emerald-500/30 text-emerald-300 text-sm font-bold flex items-center justify-center"
                    >
                      +
                    </button>
                  </div>
                </div>

                <button
                  onClick={onUndoLast}
                  disabled={!latestTx}
                  className="flex-1 h-10 rounded-[14px] bg-white/[0.08] hover:bg-white/15 disabled:opacity-40 border border-white/15 px-2 flex items-center justify-center gap-1 text-[11px] font-semibold text-white/85 truncate transition-colors"
                  title="Undo single most recent transaction"
                >
                  <Undo2 className="w-3.5 h-3.5 shrink-0" />
                  <span className="truncate tabular-nums">
                    {latestTx
                      ? `Undo (${formatMoney(latestTx.amountCents, sym, { showPlus: true, compactWhole: true })})`
                      : 'Undo'}
                  </span>
                </button>

                <button
                  onClick={() => {
                    setVoicePending(null);
                    setVoiceCountdown(null);
                    setVoiceText('');
                    setVoiceOpen(true);
                  }}
                  aria-label="Dictate Spend"
                  className="w-10 h-10 shrink-0 rounded-[14px] bg-white/12 hover:bg-white/20 border border-white/20 flex items-center justify-center text-white transition-colors"
                >
                  <Mic className="w-4 h-4" />
                </button>
              </div>

              {/* 7. Footer / Recent Log Preview */}
              <button
                onClick={() => onScreenChange('log')}
                className="w-full text-left mt-3 text-[11px] text-white/60 hover:text-white/90 truncate transition-colors tabular-nums"
              >
                {transactions.length === 0
                  ? 'No entries yet — tap to view log →'
                  : `${transactions
                      .slice(0, 3)
                      .map((tx) => {
                        const sign = tx.amountCents > 0 ? '+' : '';
                        return `${tx.note.slice(0, 12)} ${sign}${formatMoney(Math.abs(tx.amountCents), sym, { compactWhole: true })}`;
                      })
                      .join(', ')} →`}
              </button>
            </div>

            {/* Minimal Home Screen Dock Hint */}
            <div className="flex items-center justify-center gap-6 pb-1">
              <button
                onClick={() => onScreenChange('log')}
                className="text-[11px] text-white/70 hover:text-white transition-colors"
              >
                Open Transaction Log
              </button>
              <span className="text-white/30">·</span>
              <button
                onClick={() => onScreenChange('settings')}
                className="text-[11px] text-white/70 hover:text-white transition-colors"
              >
                Widget Settings
              </button>
            </div>
          </div>
        )}

        {/* SCREEN 2: TRANSACTION LOG */}
        {screen === 'log' && (
          <div className="relative z-10 flex-1 flex flex-col bg-[#0D0E12] overflow-hidden">
            <div className="px-4 py-2.5 flex items-center justify-between border-b border-white/10">
              <span className="text-sm font-bold text-white">Budget Tracker</span>
              <div className="flex items-center gap-1">
                <button
                  onClick={() => {
                    onScreenChange('home');
                    setVoiceOpen(true);
                  }}
                  aria-label="Dictate"
                  className="w-9 h-9 rounded-lg flex items-center justify-center text-slate-300 hover:bg-white/10"
                >
                  <Mic className="w-4 h-4" />
                </button>
                <button
                  onClick={() => onScreenChange('settings')}
                  aria-label="Settings"
                  className="w-9 h-9 rounded-lg flex items-center justify-center text-slate-300 hover:bg-white/10"
                >
                  <SettingsIcon className="w-4 h-4" />
                </button>
              </div>
            </div>

            <div className="p-4 space-y-3 flex-1 overflow-y-auto">
              {/* Compact Summary */}
              <div className="rounded-2xl bg-[#15161D] border border-[#262938] p-3.5 space-y-2">
                <div className="flex items-end justify-between">
                  <div>
                    <div className="text-2xl font-bold text-white tabular-nums">
                      {formatMoney(snapshot.remainingCents, sym)}
                    </div>
                    <div className="text-[11px] text-slate-400 tabular-nums">
                      left of {formatMoney(snapshot.totalAvailablePotCents, sym, { compactWhole: true })} pot
                    </div>
                  </div>
                  <div className="text-right">
                    <div className="text-xs font-semibold text-emerald-400 tabular-nums">
                      {formatMoney(snapshot.dailySafeCents, sym)} / day
                    </div>
                    <div className="text-[11px] text-slate-400">
                      {snapshot.statusLabel} · Day {snapshot.daysElapsed}/{snapshot.totalDays}
                    </div>
                  </div>
                </div>
                <PacingBarCanvas
                  spendFraction={snapshot.spendFraction}
                  paceFraction={snapshot.paceFraction}
                  status={snapshot.status}
                />
              </div>

              {/* Segmented Toggle */}
              <div className="grid grid-cols-2 gap-1 p-1 rounded-xl bg-[#15161D] border border-[#262938]">
                <button
                  onClick={() => setLogTab('current')}
                  className={`py-1.5 text-xs font-medium rounded-lg transition-colors ${
                    logTab === 'current' ? 'bg-[#262938] text-white' : 'text-slate-400'
                  }`}
                >
                  Current Cycle ({transactions.length})
                </button>
                <button
                  onClick={() => setLogTab('archived')}
                  className={`py-1.5 text-xs font-medium rounded-lg transition-colors ${
                    logTab === 'archived' ? 'bg-[#262938] text-white' : 'text-slate-400'
                  }`}
                >
                  Past Cycles ({archivedCycles.length})
                </button>
              </div>

              {logTab === 'current' ? (
                <div className="divide-y divide-white/[0.06]">
                  {transactions.length === 0 ? (
                    <p className="py-10 text-center text-xs text-slate-400">
                      No entries yet. Use the widget or tap + below.
                    </p>
                  ) : (
                    transactions.map((tx) => {
                      const isRef = tx.amountCents > 0;
                      return (
                        <div key={tx.id} className="py-2.5 flex items-center gap-3">
                          <div className="w-8 h-8 rounded-full bg-[#1C1E28] flex items-center justify-center text-slate-300 shrink-0">
                            {tx.source === 'QUICK_ADD' && <Bolt className="w-3.5 h-3.5" />}
                            {tx.source === 'VOICE' && <Mic className="w-3.5 h-3.5" />}
                            {tx.source === 'NOTIFICATION' && <Bell className="w-3.5 h-3.5" />}
                            {tx.source === 'REFUND' && <RotateCcw className="w-3.5 h-3.5 text-emerald-400" />}
                            {tx.source === 'MANUAL' && <Edit3 className="w-3.5 h-3.5" />}
                          </div>
                          <div className="flex-1 min-w-0">
                            <p className="text-xs font-medium text-white truncate">{tx.note}</p>
                            <p className="text-[10.5px] text-slate-400">
                              {new Date(tx.timestampMillis).toLocaleTimeString('en-GB', {
                                hour: '2-digit',
                                minute: '2-digit',
                              })}{' '}
                              · {tx.source}
                            </p>
                          </div>
                          <span
                            className={`text-xs font-bold tabular-nums ${
                              isRef ? 'text-emerald-400' : 'text-white'
                            }`}
                          >
                            {formatMoney(tx.amountCents, sym, { showPlus: true })}
                          </span>
                          <button
                            onClick={() => onDeleteTransaction(tx.id)}
                            aria-label="Delete transaction"
                            className="p-1.5 text-slate-500 hover:text-red-400 transition-colors"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      );
                    })
                  )}
                </div>
              ) : (
                <div className="space-y-2.5">
                  <div className="rounded-xl bg-[#15161D] border border-[#262938] p-3.5 flex items-center justify-between">
                    <div className="flex items-center gap-2.5">
                      <PiggyBank className="w-4 h-4 text-emerald-400" />
                      <div>
                        <p className="text-xs font-semibold text-white">Total Saved Pot</p>
                        <p className="text-[11px] text-slate-400">Cumulative swept leftovers</p>
                      </div>
                    </div>
                    <span className="text-base font-bold text-emerald-400 tabular-nums">
                      {formatMoney(settings.totalSavedCents, sym)}
                    </span>
                  </div>

                  {archivedCycles.map((cycle) => (
                    <div
                      key={cycle.cycleKey}
                      className="rounded-xl bg-[#15161D] border border-[#262938] p-3 space-y-1"
                    >
                      <div className="flex items-center justify-between text-xs">
                        <span className="font-semibold text-white">{cycle.label}</span>
                        <span
                          className={`font-bold tabular-nums ${
                            cycle.endingBalanceCents >= 0 ? 'text-emerald-400' : 'text-red-400'
                          }`}
                        >
                          {formatMoney(cycle.endingBalanceCents, sym, { showPlus: true })}
                        </span>
                      </div>
                      <p className="text-[11px] text-slate-400 tabular-nums">
                        Spent {formatMoney(cycle.totalSpentCents, sym)} of{' '}
                        {formatMoney(cycle.budgetCapCents + cycle.rolloverInCents, sym)} · {cycle.rolloverModeApplied}
                      </p>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="p-3 border-t border-white/10">
              <button
                onClick={() => openNumpad(false)}
                className="w-full py-2.5 rounded-xl text-xs font-bold text-slate-950 transition-colors"
                style={{ backgroundColor: settings.accentHex }}
              >
                + Log Manual Spend
              </button>
            </div>
          </div>
        )}

        {/* SCREEN 3: SETTINGS */}
        {screen === 'settings' && (
          <div className="relative z-10 flex-1 flex flex-col bg-[#0D0E12] overflow-hidden">
            <div className="px-3 py-2.5 flex items-center gap-2 border-b border-white/10">
              <button
                onClick={() => onScreenChange('home')}
                aria-label="Back"
                className="w-8 h-8 rounded-lg flex items-center justify-center text-slate-300 hover:bg-white/10"
              >
                <ArrowLeft className="w-4 h-4" />
              </button>
              <span className="text-sm font-bold text-white">Settings</span>
            </div>

            <div className="flex-1 overflow-y-auto p-3.5 space-y-4 text-xs">
              {/* Budget & Currency */}
              <div className="rounded-2xl bg-[#15161D] border border-[#262938] p-3.5 space-y-2.5">
                <p className="font-semibold text-white">Budget & Payday Cycle</p>
                <div className="grid grid-cols-3 gap-2">
                  <label className="col-span-2 block">
                    <span className="text-[11px] text-slate-400">Monthly Cap</span>
                    <input
                      type="number"
                      value={Math.round(settings.monthlyBudgetCents / 100)}
                      onChange={(e) => {
                        const v = Math.max(10, Number(e.target.value) || 800);
                        onUpdateSettings({ monthlyBudgetCents: v * 100 });
                      }}
                      className="mt-1 w-full bg-[#0D0E12] border border-[#2B2E3D] rounded-lg px-2.5 py-1.5 text-white tabular-nums"
                    />
                  </label>
                  <label className="block">
                    <span className="text-[11px] text-slate-400">Symbol</span>
                    <select
                      value={settings.currencySymbol}
                      onChange={(e) => onUpdateSettings({ currencySymbol: e.target.value })}
                      className="mt-1 w-full bg-[#0D0E12] border border-[#2B2E3D] rounded-lg px-2 py-1.5 text-white"
                    >
                      <option value="£">£</option>
                      <option value="$">$</option>
                      <option value="€">€</option>
                    </select>
                  </label>
                </div>

                <div className="grid grid-cols-2 gap-2">
                  <label className="block">
                    <span className="text-[11px] text-slate-400">Payday Rule</span>
                    <select
                      value={settings.paydayRuleType}
                      onChange={(e) =>
                        onUpdateSettings({ paydayRuleType: e.target.value as PaydayRuleType })
                      }
                      className="mt-1 w-full bg-[#0D0E12] border border-[#2B2E3D] rounded-lg px-2 py-1.5 text-white"
                    >
                      <option value="FIXED_DAY">Specific day</option>
                      <option value="LAST_FRIDAY">Last Friday</option>
                    </select>
                  </label>
                  {settings.paydayRuleType === 'FIXED_DAY' && (
                    <label className="block">
                      <span className="text-[11px] text-slate-400">Day (1–31)</span>
                      <input
                        type="number"
                        min={1}
                        max={31}
                        value={settings.paydayDay}
                        onChange={(e) =>
                          onUpdateSettings({
                            paydayDay: Math.max(1, Math.min(31, Number(e.target.value) || 25)),
                          })
                        }
                        className="mt-1 w-full bg-[#0D0E12] border border-[#2B2E3D] rounded-lg px-2.5 py-1.5 text-white tabular-nums"
                      />
                    </label>
                  )}
                </div>

                <label className="block">
                  <span className="text-[11px] text-slate-400">Rollover Mode</span>
                  <select
                    value={settings.rolloverMode}
                    onChange={(e) => onUpdateSettings({ rolloverMode: e.target.value as RolloverMode })}
                    className="mt-1 w-full bg-[#0D0E12] border border-[#2B2E3D] rounded-lg px-2 py-1.5 text-white"
                  >
                    <option value="RESET_ZERO">Reset to zero</option>
                    <option value="ROLLOVER_POT">Roll over into next pot</option>
                    <option value="MOVE_TO_SAVED">Move leftover to Total Saved</option>
                  </select>
                </label>
              </div>

              {/* Widget Glass Opacity & Accent */}
              <div className="rounded-2xl bg-[#15161D] border border-[#262938] p-3.5 space-y-2.5">
                <div className="flex items-center justify-between">
                  <span className="font-semibold text-white">Widget Glass Opacity</span>
                  <span className="text-slate-400 tabular-nums">{Math.round(settings.widgetOpacity * 100)}%</span>
                </div>
                <input
                  type="range"
                  min={0.35}
                  max={1}
                  step={0.05}
                  value={settings.widgetOpacity}
                  onChange={(e) => onUpdateSettings({ widgetOpacity: parseFloat(e.target.value) })}
                  className="w-full accent-emerald-500"
                />
                <div className="flex items-center gap-2 pt-1">
                  {ACCENTS.map((a) => (
                    <button
                      key={a.hex}
                      onClick={() => onUpdateSettings({ accentHex: a.hex })}
                      aria-label={a.name}
                      className={`w-6 h-6 rounded-full border-2 ${
                        settings.accentHex === a.hex ? 'border-white' : 'border-transparent'
                      }`}
                      style={{ backgroundColor: a.hex }}
                    />
                  ))}
                </div>
              </div>

              {/* Voice & Notification Toggles */}
              <div className="rounded-2xl bg-[#15161D] border border-[#262938] p-3.5 space-y-3">
                <p className="font-semibold text-white">Voice & Bank Capture</p>
                <label className="flex items-center justify-between gap-2 cursor-pointer">
                  <span className="text-slate-300">Voice: Auto-save immediately</span>
                  <input
                    type="checkbox"
                    checked={settings.voiceAutoSave}
                    onChange={(e) => onUpdateSettings({ voiceAutoSave: e.target.checked })}
                    className="accent-emerald-500 w-4 h-4"
                  />
                </label>
                <label className="flex items-center justify-between gap-2 cursor-pointer">
                  <span className="text-slate-300">Bank Listener: Auto-deduct</span>
                  <input
                    type="checkbox"
                    checked={settings.notifAutoDeduct}
                    onChange={(e) => onUpdateSettings({ notifAutoDeduct: e.target.checked })}
                    className="accent-emerald-500 w-4 h-4"
                  />
                </label>

                <div className="pt-1 border-t border-white/10 space-y-1.5">
                  <span className="text-[11px] font-medium text-slate-300">Test Notification Parser</span>
                  <input
                    type="text"
                    value={parserSample}
                    onChange={(e) => setParserSample(e.target.value)}
                    className="w-full bg-[#0D0E12] border border-[#2B2E3D] rounded-lg px-2.5 py-1.5 text-[11.5px] text-white"
                  />
                  <p className={`text-[11px] ${parsedSample ? 'text-emerald-400' : 'text-slate-500'}`}>
                    {parsedSample
                      ? `Matched ${formatMoney(parsedSample.isRefund ? parsedSample.amountCents : -parsedSample.amountCents, sym, { showPlus: true })} · ${parsedSample.merchant}`
                      : 'No transaction matched.'}
                  </p>
                </div>
              </div>

              {/* Crash & Error Logs Link */}
              <button
                onClick={() => onScreenChange('logs')}
                className="w-full rounded-2xl bg-[#15161D] border border-[#262938] p-3.5 flex items-center justify-between hover:border-white/25 transition-colors"
              >
                <div className="flex items-center gap-2.5">
                  <Bug className="w-4 h-4 text-amber-400" />
                  <div className="text-left">
                    <p className="font-semibold text-white">Crash & Error Logs</p>
                    <p className="text-[11px] text-slate-400">{errorLogs.length} entries recorded</p>
                  </div>
                </div>
                <span className="text-emerald-400 font-semibold">View →</span>
              </button>
            </div>
          </div>
        )}

        {/* SCREEN 4: CRASH & ERROR LOGS */}
        {screen === 'logs' && (
          <div className="relative z-10 flex-1 flex flex-col bg-[#0D0E12] overflow-hidden">
            <div className="px-3 py-2.5 flex items-center justify-between border-b border-white/10">
              <div className="flex items-center gap-2">
                <button
                  onClick={() => onScreenChange('settings')}
                  aria-label="Back"
                  className="w-8 h-8 rounded-lg flex items-center justify-center text-slate-300 hover:bg-white/10"
                >
                  <ArrowLeft className="w-4 h-4" />
                </button>
                <span className="text-sm font-bold text-white">Error Logs ({errorLogs.length})</span>
              </div>
              <div className="flex items-center gap-1">
                <button
                  onClick={async () => {
                    const txt = errorLogs
                      .map((l) => `[${new Date(l.timestampMillis).toISOString()}] [${l.tag}] ${l.message}\n${l.stackTrace}`)
                      .join('\n---\n');
                    await navigator.clipboard.writeText(txt || 'No logs');
                    setCopiedLogs(true);
                    setTimeout(() => setCopiedLogs(false), 1400);
                  }}
                  aria-label="Copy all logs"
                  className="w-8 h-8 rounded-lg flex items-center justify-center text-slate-300 hover:bg-white/10"
                >
                  {copiedLogs ? <Check className="w-4 h-4 text-emerald-400" /> : <Copy className="w-4 h-4" />}
                </button>
                <button
                  onClick={onClearErrorLogs}
                  aria-label="Clear logs"
                  className="w-8 h-8 rounded-lg flex items-center justify-center text-slate-300 hover:bg-white/10"
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>
            </div>

            <div className="flex-1 overflow-y-auto p-3.5 space-y-2.5">
              {errorLogs.length === 0 ? (
                <p className="py-12 text-center text-xs text-slate-400">No crashes or errors recorded.</p>
              ) : (
                errorLogs.map((log) => (
                  <div
                    key={log.id}
                    className={`rounded-xl bg-[#15161D] border p-3 space-y-1 ${
                      log.isFatal ? 'border-red-500/40' : 'border-[#262938]'
                    }`}
                  >
                    <div className="flex items-center justify-between text-[11px]">
                      <span className={`font-bold ${log.isFatal ? 'text-red-400' : 'text-amber-400'}`}>
                        {log.isFatal ? 'FATAL' : 'ERROR'} · {log.tag}
                      </span>
                      <span className="text-slate-500 tabular-nums">
                        {new Date(log.timestampMillis).toLocaleTimeString('en-GB')}
                      </span>
                    </div>
                    <p className="text-xs text-slate-200">{log.message}</p>
                    {log.stackTrace && (
                      <pre className="text-[10px] font-mono text-slate-400 overflow-x-auto pt-1">
                        {log.stackTrace}
                      </pre>
                    )}
                  </div>
                ))
              )}
            </div>
          </div>
        )}

        {/* TRANSPARENT FLOATING NUMPAD OVERLAY */}
        {numpadOpen && (
          <div className="absolute inset-0 z-40 bg-black/50 backdrop-blur-[2px] flex items-end p-3">
            <div className="w-full rounded-[26px] bg-[#14141A]/95 border border-white/20 p-4 space-y-3 shadow-2xl">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-1 p-0.5 rounded-xl bg-white/10">
                  <button
                    onClick={() => setNumpadRefund(false)}
                    className={`px-3 py-1 rounded-lg text-xs font-semibold transition-colors ${
                      !numpadRefund ? 'bg-red-500/25 text-white' : 'text-white/60'
                    }`}
                  >
                    − Spend
                  </button>
                  <button
                    onClick={() => setNumpadRefund(true)}
                    className={`px-3 py-1 rounded-lg text-xs font-semibold transition-colors ${
                      numpadRefund ? 'bg-emerald-500/25 text-emerald-300' : 'text-white/60'
                    }`}
                  >
                    + Refund
                  </button>
                </div>
                <button
                  onClick={() => setNumpadOpen(false)}
                  aria-label="Close numpad"
                  className="w-8 h-8 rounded-lg flex items-center justify-center text-white/70 hover:text-white"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>

              <div
                className={`text-right text-3xl font-bold tabular-nums ${
                  numpadRefund ? 'text-emerald-300' : 'text-white'
                }`}
              >
                {numpadRefund ? '+' : '−'}
                {sym}
                {numpadInput || '0.00'}
              </div>

              <input
                type="text"
                value={numpadNote}
                onChange={(e) => setNumpadNote(e.target.value.slice(0, 40))}
                placeholder="Optional note (e.g. Coffee, Tesco)"
                className="w-full bg-white/[0.06] border border-white/15 rounded-xl px-3 py-2 text-xs text-white placeholder:text-white/40 focus:outline-none focus:border-white/40"
              />

              <div className="grid grid-cols-3 gap-2">
                {['1', '2', '3', '4', '5', '6', '7', '8', '9', '.', '0', 'DEL'].map((k) => (
                  <button
                    key={k}
                    onClick={() => handleNumpadKey(k)}
                    className="h-11 rounded-xl bg-white/10 hover:bg-white/20 active:scale-95 text-white font-semibold text-base flex items-center justify-center transition-all"
                  >
                    {k === 'DEL' ? <Delete className="w-4 h-4" /> : k}
                  </button>
                ))}
              </div>

              <button
                onClick={commitNumpad}
                disabled={(parseFloat(numpadInput) || 0) <= 0}
                className="w-full h-11 rounded-xl bg-emerald-500 disabled:bg-white/10 disabled:text-white/30 text-slate-950 font-bold text-xs flex items-center justify-center gap-1.5 transition-colors"
              >
                <Check className="w-4 h-4" />
                {numpadRefund ? 'Save Refund' : 'Deduct from Pot'}
              </button>
            </div>
          </div>
        )}

        {/* TRANSPARENT FLOATING VOICE DICTATION OVERLAY */}
        {voiceOpen && (
          <div className="absolute inset-0 z-40 bg-black/50 backdrop-blur-[2px] flex items-end p-3">
            <div className="w-full rounded-[26px] bg-[#14141A]/95 border border-white/20 p-4 space-y-3 shadow-2xl">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <div className="w-8 h-8 rounded-full bg-emerald-500/20 flex items-center justify-center text-emerald-400">
                    <Mic className="w-4 h-4" />
                  </div>
                  <span className="text-sm font-bold text-white">Dictate Spend</span>
                </div>
                <button
                  onClick={() => {
                    setVoicePending(null);
                    setVoiceCountdown(null);
                    setVoiceOpen(false);
                  }}
                  aria-label="Close voice overlay"
                  className="w-8 h-8 rounded-lg flex items-center justify-center text-white/70 hover:text-white"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>

              {voicePending ? (
                <div className="space-y-3">
                  <div className="text-2xl font-bold text-white tabular-nums">
                    {formatMoney(
                      voicePending.isRefund ? voicePending.amountCents : -voicePending.amountCents,
                      sym,
                      { showPlus: true }
                    )}{' '}
                    · {voicePending.note}
                  </div>
                  <p className="text-xs text-slate-400">
                    Auto-committing in {voiceCountdown}s (2-second undo/confirm pill)
                  </p>
                  <div className="grid grid-cols-2 gap-2">
                    <button
                      onClick={() => {
                        setVoicePending(null);
                        setVoiceCountdown(null);
                      }}
                      className="py-2 rounded-xl border border-white/20 text-xs font-semibold text-white hover:bg-white/10"
                    >
                      Undo
                    </button>
                    <button
                      onClick={() => setVoiceCountdown(0)}
                      className="py-2 rounded-xl bg-emerald-500 text-slate-950 text-xs font-bold hover:bg-emerald-400"
                    >
                      Save Now
                    </button>
                  </div>
                </div>
              ) : (
                <div className="space-y-2.5">
                  <p className="text-xs text-slate-400">
                    Type or pick a UK spoken phrase to run the local <code className="text-slate-200">VoiceSpendParser</code>:
                  </p>
                  <div className="flex gap-1.5">
                    <input
                      type="text"
                      value={voiceText}
                      onChange={(e) => setVoiceText(e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') triggerVoiceParse(voiceText);
                      }}
                      placeholder="e.g. six pounds fifty at Greggs"
                      className="flex-1 bg-white/[0.06] border border-white/15 rounded-xl px-3 py-2 text-xs text-white placeholder:text-white/40 focus:outline-none focus:border-emerald-500/60"
                    />
                    <button
                      onClick={() => triggerVoiceParse(voiceText)}
                      className="px-3.5 rounded-xl bg-emerald-500 text-slate-950 text-xs font-bold hover:bg-emerald-400"
                    >
                      Parse
                    </button>
                  </div>
                  <div className="flex flex-wrap gap-1.5 pt-1">
                    {[
                      'Coffee three twenty',
                      'six pounds fifty at Greggs',
                      '5 quid petrol',
                      '99p drink',
                    ].map((sample) => (
                      <button
                        key={sample}
                        onClick={() => {
                          setVoiceText(sample);
                          triggerVoiceParse(sample);
                        }}
                        className="px-2.5 py-1 rounded-lg bg-white/[0.07] hover:bg-white/15 text-[11px] text-slate-200 transition-colors"
                      >
                        “{sample}”
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
