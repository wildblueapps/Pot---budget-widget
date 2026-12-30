export type TransactionSource = 'MANUAL' | 'QUICK_ADD' | 'VOICE' | 'NOTIFICATION' | 'REFUND';
export type PaydayRuleType = 'FIXED_DAY' | 'LAST_FRIDAY';
export type RolloverMode = 'RESET_ZERO' | 'ROLLOVER_POT' | 'MOVE_TO_SAVED';
export type PacingStatus = 'ON_TRACK' | 'CAUTION' | 'DANGER';

export interface TransactionItem {
  id: number;
  amountCents: number; // negative = spend, positive = refund
  note: string;
  source: TransactionSource;
  timestampMillis: number;
}

export interface ArchivedCycle {
  cycleKey: string;
  label: string;
  budgetCapCents: number;
  rolloverInCents: number;
  totalSpentCents: number;
  endingBalanceCents: number;
  rolloverModeApplied: RolloverMode;
}

export interface ErrorLogEntry {
  id: number;
  timestampMillis: number;
  tag: string;
  message: string;
  stackTrace: string;
  isFatal: boolean;
}

export interface SimulatorSettings {
  monthlyBudgetCents: number;
  currencySymbol: string;
  paydayRuleType: PaydayRuleType;
  paydayDay: number;
  rolloverMode: RolloverMode;
  totalSavedCents: number;
  activeRolloverCents: number;
  quickAddPresetsCents: [number, number, number, number];
  widgetOpacity: number;
  accentHex: string;
  voiceAutoSave: boolean;
  notifListenerEnabled: boolean;
  notifAutoDeduct: boolean;
  notifDuplicateWindowMinutes: number;
  monitoredApps: string[];
  githubRepo: string;
}

export interface PacingSnapshot {
  totalAvailablePotCents: number;
  remainingCents: number;
  totalSpentCents: number;
  daysElapsed: number;
  totalDays: number;
  daysLeft: number;
  dailySafeCents: number;
  paceFraction: number;
  spendFraction: number;
  status: PacingStatus;
  statusLabel: string;
  nextPaydayLabel: string;
}

export function formatMoney(
  amountCents: number,
  symbol: string,
  opts?: { showPlus?: boolean; compactWhole?: boolean }
): string {
  const negative = amountCents < 0;
  const abs = Math.abs(Math.round(amountCents));
  const whole = Math.floor(abs / 100);
  const frac = abs % 100;
  const prefix = negative ? `-${symbol}` : opts?.showPlus && amountCents > 0 ? `+${symbol}` : symbol;
  if (opts?.compactWhole && frac === 0) {
    return `${prefix}${whole}`;
  }
  return `${prefix}${whole}.${frac.toString().padStart(2, '0')}`;
}

export function paydayForMonth(year: number, monthIndex: number, rule: PaydayRuleType, day: number): Date {
  const lastDayOfMonth = new Date(year, monthIndex + 1, 0).getDate();
  if (rule === 'FIXED_DAY') {
    const clamped = Math.max(1, Math.min(day, lastDayOfMonth));
    return new Date(year, monthIndex, clamped);
  }
  // Last Friday of month
  const d = new Date(year, monthIndex, lastDayOfMonth);
  while (d.getDay() !== 5) {
    d.setDate(d.getDate() - 1);
  }
  return d;
}

export function calculatePacingSnapshot(
  settings: SimulatorSettings,
  transactions: TransactionItem[],
  dayOffsetOverride?: number | null
): PacingSnapshot {
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const thisMonthPayday = paydayForMonth(today.getFullYear(), today.getMonth(), settings.paydayRuleType, settings.paydayDay);

  let cycleStart: Date;
  let nextPayday: Date;
  if (today >= thisMonthPayday) {
    cycleStart = thisMonthPayday;
    const nextMonth = new Date(today.getFullYear(), today.getMonth() + 1, 1);
    nextPayday = paydayForMonth(nextMonth.getFullYear(), nextMonth.getMonth(), settings.paydayRuleType, settings.paydayDay);
  } else {
    const prevMonth = new Date(today.getFullYear(), today.getMonth() - 1, 1);
    cycleStart = paydayForMonth(prevMonth.getFullYear(), prevMonth.getMonth(), settings.paydayRuleType, settings.paydayDay);
    nextPayday = thisMonthPayday;
  }

  const msPerDay = 86_400_000;
  const totalDays = Math.max(1, Math.round((nextPayday.getTime() - cycleStart.getTime()) / msPerDay));
  const naturalElapsed = Math.max(1, Math.min(totalDays, Math.round((today.getTime() - cycleStart.getTime()) / msPerDay) + 1));
  const daysElapsed = dayOffsetOverride != null ? Math.max(1, Math.min(totalDays, dayOffsetOverride)) : naturalElapsed;
  const daysLeft = Math.max(1, totalDays - daysElapsed + 1);

  const rollover = settings.rolloverMode === 'ROLLOVER_POT' ? settings.activeRolloverCents : 0;
  const totalPot = Math.max(1, settings.monthlyBudgetCents + rollover);
  const netTx = transactions.reduce((sum, tx) => sum + tx.amountCents, 0);
  const totalSpent = transactions.filter((t) => t.amountCents < 0).reduce((s, t) => s + Math.abs(t.amountCents), 0);
  const remaining = settings.monthlyBudgetCents + rollover + netTx;
  const dailySafe = remaining > 0 ? Math.floor(remaining / daysLeft) : 0;

  const paceFraction = Math.max(0, Math.min(1, daysElapsed / totalDays));
  const netUsed = Math.max(0, totalPot - remaining);
  const spendFraction = Math.max(0, netUsed / totalPot);

  const delta = spendFraction - paceFraction;
  let status: PacingStatus = 'ON_TRACK';
  let statusLabel = 'On Track';
  if (remaining <= 0 || delta > 0.15) {
    status = 'DANGER';
    statusLabel = remaining <= 0 ? 'Over Budget' : 'Over Pace';
  } else if (delta > 0) {
    status = 'CAUTION';
    statusLabel = 'Caution';
  }

  const nextPaydayLabel = nextPayday.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' });

  return {
    totalAvailablePotCents: totalPot,
    remainingCents: remaining,
    totalSpentCents: totalSpent,
    daysElapsed,
    totalDays,
    daysLeft,
    dailySafeCents: dailySafe,
    paceFraction,
    spendFraction,
    status,
    statusLabel,
    nextPaydayLabel,
  };
}

// Mirror of VoiceSpendParser.kt
const FILLER_WORDS = new Set([
  'spent', 'spend', 'bought', 'buy', 'paid', 'pay', 'cost',
  'on', 'at', 'for', 'in', 'from', 'about', 'around', 'just',
  'a', 'an', 'the', 'my', 'some', 'i', 'today', 'earlier',
]);
const REFUND_TRIGGERS = ['refund', 'refunded', 'received', 'cashback', 'income', 'returned'];
const UNIT_WORDS: Record<string, number> = {
  zero: 0, oh: 0, one: 1, two: 2, three: 3, four: 4, five: 5,
  six: 6, seven: 7, eight: 8, nine: 9, ten: 10, eleven: 11,
  twelve: 12, thirteen: 13, fourteen: 14, fifteen: 15,
  sixteen: 16, seventeen: 17, eighteen: 18, nineteen: 19,
};
const TENS_WORDS: Record<string, number> = {
  twenty: 20, thirty: 30, forty: 40, fifty: 50,
  sixty: 60, seventy: 70, eighty: 80, ninety: 90,
};

export interface ParsedVoiceResult {
  amountCents: number;
  note: string;
  isRefund: boolean;
}

export function parseVoiceSpend(rawInput: string): ParsedVoiceResult | null {
  const cleaned = rawInput.trim();
  if (!cleaned) return null;
  let working = cleaned.toLowerCase();
  const isRefund = REFUND_TRIGGERS.some((w) => new RegExp(`\\b${w}\\b`).test(working));
  let amountCents: number | null = null;

  const symMatch = working.match(/([£$€])\s*(\d+(?:\.\d{1,2})?)/);
  if (symMatch) {
    amountCents = Math.round(parseFloat(symMatch[2]) * 100);
    working = working.replace(symMatch[0], ' ');
  }

  if (amountCents === null) {
    const penceMatch = working.match(/\b(\d{1,3})\s*(?:p|pence)\b/);
    if (penceMatch) {
      amountCents = parseInt(penceMatch[1], 10);
      working = working.replace(penceMatch[0], ' ');
    }
  }

  if (amountCents === null) {
    const quidMatch = working.match(/\b(\d+(?:\.\d{1,2})?)\s*(?:pounds?|quid|dollars?|euros?)(?:\s+(?:and\s+)?(\d{1,2})(?:\s*(?:p|pence))?)?\b/);
    if (quidMatch) {
      const major = parseFloat(quidMatch[1]);
      const minor = quidMatch[2] ? parseInt(quidMatch[2], 10) : 0;
      amountCents = Math.round(major * 100) + (!quidMatch[1].includes('.') ? minor : 0);
      working = working.replace(quidMatch[0], ' ');
    }
  }

  if (amountCents === null) {
    const decMatch = working.match(/\b(\d+\.\d{1,2})\b/);
    if (decMatch) {
      amountCents = Math.round(parseFloat(decMatch[1]) * 100);
      working = working.replace(decMatch[0], ' ');
    }
  }

  if (amountCents === null) {
    if (/\bfiver\b/.test(working)) {
      amountCents = 500;
      working = working.replace(/\bfiver\b/, ' ');
    } else if (/\btenner\b/.test(working)) {
      amountCents = 1000;
      working = working.replace(/\btenner\b/, ' ');
    }
  }

  if (amountCents === null) {
    const tokens = working.split(/\s+/).filter(Boolean);
    const consumed = new Array(tokens.length).fill(false);

    const readNum = (idx: number): [number, number] | null => {
      if (idx >= tokens.length) return null;
      const w0 = tokens[idx].replace(/[^a-z]/g, '');
      if (w0 in TENS_WORDS) {
        if (idx + 1 < tokens.length) {
          const w1 = tokens[idx + 1].replace(/[^a-z]/g, '');
          if (w1 in UNIT_WORDS && UNIT_WORDS[w1] >= 1 && UNIT_WORDS[w1] <= 9) {
            return [TENS_WORDS[w0] + UNIT_WORDS[w1], idx + 2];
          }
        }
        return [TENS_WORDS[w0], idx + 1];
      }
      if (w0 in UNIT_WORDS) return [UNIT_WORDS[w0], idx + 1];
      return null;
    };

    for (let i = 0; i < tokens.length; i++) {
      const first = readNum(i);
      if (!first) continue;
      const [v1, after1] = first;
      let cursor = after1;

      if (cursor < tokens.length && ['p', 'pence'].includes(tokens[cursor].replace(/[^a-z]/g, ''))) {
        for (let k = i; k <= cursor; k++) consumed[k] = true;
        amountCents = v1;
        break;
      }

      if (cursor < tokens.length && ['pound', 'pounds', 'quid', 'dollar', 'dollars', 'euro', 'euros'].includes(tokens[cursor].replace(/[^a-z]/g, ''))) {
        cursor++;
        if (cursor < tokens.length && tokens[cursor] === 'and') cursor++;
        let pence = 0;
        const second = readNum(cursor);
        if (second && second[0] >= 1 && second[0] <= 99) {
          pence = second[0];
          cursor = second[1];
          if (cursor < tokens.length && ['p', 'pence'].includes(tokens[cursor].replace(/[^a-z]/g, ''))) cursor++;
        }
        for (let k = i; k < cursor; k++) consumed[k] = true;
        amountCents = v1 * 100 + pence;
        break;
      }

      if (v1 >= 1 && v1 <= 99 && cursor < tokens.length) {
        const second = readNum(cursor);
        if (second && second[0] >= 10 && second[0] <= 99) {
          for (let k = i; k < second[1]; k++) consumed[k] = true;
          amountCents = v1 * 100 + second[0];
          break;
        }
      }
    }

    if (amountCents !== null) {
      working = tokens.filter((_, idx) => !consumed[idx]).join(' ');
    }
  }

  if (amountCents === null) {
    const intMatch = working.match(/\b(\d{1,4})\b/);
    if (intMatch) {
      amountCents = parseInt(intMatch[1], 10) * 100;
      working = working.replace(intMatch[0], ' ');
    }
  }

  if (!amountCents || amountCents <= 0) return null;

  const noteTokens = working
    .replace(/[^a-zA-Z0-9'&\s-]/g, ' ')
    .split(/\s+/)
    .filter(Boolean)
    .filter((w) => !FILLER_WORDS.has(w) && !['pound', 'pounds', 'quid', 'pence', 'p'].includes(w) && !(isRefund && REFUND_TRIGGERS.includes(w)));

  const note = noteTokens.length
    ? noteTokens.map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join(' ').slice(0, 40)
    : isRefund
      ? 'Refund'
      : 'Voice spend';

  return { amountCents, note, isRefund };
}

// Mirror of BankNotificationParser.kt
export interface ParsedBankNotif {
  amountCents: number;
  merchant: string;
  isRefund: boolean;
}

export function parseBankNotification(rawText: string): ParsedBankNotif | null {
  const combined = rawText.trim();
  if (!combined) return null;
  const lower = combined.toLowerCase();
  if (['declined', 'failed', 'verification code', 'otp', 'one-time passcode'].some((k) => lower.includes(k))) {
    return null;
  }

  const amountMatch = combined.match(/(?:[£$€]|GBP|USD|EUR)\s*(\d{1,5}(?:,\d{3})*(?:\.\d{1,2})?)/i);
  if (!amountMatch) return null;
  const amountCents = Math.round(parseFloat(amountMatch[1].replace(/,/g, '')) * 100);
  if (!amountCents || amountCents <= 0) return null;

  const isRefund = ['refund', 'refunded', 'credited', 'cashback', 'received', 'returned'].some((k) => lower.includes(k));

  let merchant = 'Card payment';
  const prepMatch = combined.match(/\b(?:at|to|from|with|merchant:?)\s+([A-Za-z0-9][A-Za-z0-9&'’.\-\s]{1,36}?)(?=\s+(?:on|using|with|card|ending|was|for|via|balance)\b|[.,!•\n]|$)/i);
  if (prepMatch) {
    merchant = prepMatch[1].trim();
  } else {
    const beforeMatch = combined.match(/^([A-Za-z0-9][A-Za-z0-9&'’.\-\s]{1,32}?)\s*(?:[•·|:\-–—])\s*(?:[£$€]|GBP|USD|EUR)/i);
    if (beforeMatch) {
      const candidate = beforeMatch[1].trim();
      if (!['google wallet', 'barclays', 'chase', 'amex', 'monzo', 'starling'].includes(candidate.toLowerCase())) {
        merchant = candidate;
      }
    }
  }

  return { amountCents, merchant: merchant.slice(0, 32), isRefund };
}
