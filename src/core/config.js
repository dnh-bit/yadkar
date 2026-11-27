/**
 * Update-check config — the single fixed key both web and Android builds use.
 * Bump APP_VERSION here (and package.json / build.gradle) for each release;
 * the app compares against GitHub's latest release and prompts when newer.
 */
export const APP_VERSION = '0.0.4';

export const UPDATE_CHECK_URL = 'https://api.github.com/repos/dnh-bit/yadkar/releases/latest';

/** How often to re-check (ms). */
export const UPDATE_CHECK_INTERVAL_MS = 12 * 60 * 60 * 1000; // 12h

/** Where the user is sent to download. */
export const RELEASES_PAGE = 'https://github.com/dnh-bit/yadkar/releases/latest';
