/**
 * Persian/English text utilities.
 */

const DIGIT_MAP_FA = { '۰': '0', '۱': '1', '۲': '2', '۳': '3', '۴': '4', '۵': '5', '۶': '6', '۷': '7', '۸': '8', '۹': '9' };
const DIGIT_MAP_AR = { '٠': '0', '١': '1', '٢': '2', '٣': '3', '٤': '4', '٥': '5', '٦': '6', '٧': '7', '٨': '8', '٩': '9' };
const FA_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'];

/** Convert Persian (۰-۹) and Arabic-Indic (٠-٩) digits to ASCII 0-9. */
export function normalizeDigits(str) {
  return String(str).replace(/[۰-۹٠-٩]/g, (ch) => DIGIT_MAP_FA[ch] ?? DIGIT_MAP_AR[ch] ?? ch);
}

/** Convert ASCII digits to Persian digits. */
export function faDigits(str) {
  return String(str).replace(/[0-9]/g, (ch) => FA_DIGITS[Number(ch)]);
}

// Arabic diacritics, Quranic marks, kashida/tatweel.
const DIACRITICS_RE = /[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u08D3-\u08FF\u0640]/g;

const CHAR_MAP = new Map(Object.entries({
  '\u0622': '\u0627', // آ -> ا
  '\u0623': '\u0627', // أ -> ا
  '\u0625': '\u0627', // إ -> ا
  '\u0671': '\u0627', // ٱ -> ا
  '\u0649': '\u06CC', // ى -> ی
  '\u064A': '\u06CC', // ي -> ی
  '\u06CC': '\u06CC',
  '\u0643': '\u06A9', // ك -> ک
  '\u06A9': '\u06A9',
  '\u0629': '\u0647', // ة -> ه
  '\u06C0': '\u0647', // ۀ -> ه
  '\u06C1': '\u0647', // ہ -> ه
  '\u0624': '\u0648', // ؤ -> و
  '\u0626': '\u06CC', // ئ -> ی
  '\u0621': '',       // ء removed
  '\u200C': ' ',      // ZWNJ -> space
  '\u200B': '',       // zero-width space removed
  '\u200D': '',       // ZWJ removed
  '\u00A0': ' ',      // nbsp -> space
  '\uFEFF': '',
}));

/**
 * Normalize Persian/Arabic text for robust searching:
 * unify letter variants, remove diacritics/kashida, ZWNJ -> space,
 * lowercase latin, collapse whitespace.
 */
export function normalizeFa(str) {
  let s = normalizeDigits(String(str ?? ''));
  s = s.replace(DIACRITICS_RE, '');
  let out = '';
  for (const ch of s) out += CHAR_MAP.get(ch) ?? ch;
  return out.toLowerCase().replace(/\s+/g, ' ').trim();
}

/** Simple HTML escaping for safe rendering. */
export function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}
