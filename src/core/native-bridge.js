/**
 * Native Android notification bridge for the WebView shell.
 * MainActivity exposes window.YadkarAndroid { notify(id,title,body), requestPermission(), hasPermission() }
 * Falls back to Web Notifications when the bridge is absent (pure browser/PWA).
 */

export function hasNativeBridge() {
  return typeof window !== 'undefined' && !!window.YadkarAndroid;
}

export function nativeNotify(tag, title, body) {
  if (!hasNativeBridge()) return false;
  try { window.YadkarAndroid.notify(String(tag), String(title), String(body)); return true; }
  catch { return false; }
}

export function nativeHasPermission() {
  if (!hasNativeBridge()) return true;
  try { return window.YadkarAndroid.hasPermission() === true; } catch { return false; }
}

export function nativeRequestPermission() {
  if (!hasNativeBridge()) return;
  try { window.YadkarAndroid.requestPermission(); } catch { /* ignore */ }
}
