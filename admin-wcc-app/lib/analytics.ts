export const CONSENT_STORAGE_KEY = 'wcc_admin_analytics_consent';
export const GA_READY_EVENT = 'wcc:admin-ga-ready';

export type AnalyticsConsent = 'granted' | 'denied';
export type AnalyticsEventParams = Record<string, string | number | boolean | undefined>;

const GA_MEASUREMENT_ID_PATTERN = /^G-[A-Z0-9]+$/i;
const LOCAL_HOSTNAMES = new Set(['localhost', '127.0.0.1', '::1', '[::1]', '0.0.0.0']);
const SENSITIVE_ROUTES = new Set(['/reset-password']);
const ROLE_PRIORITY = ['ADMIN', 'MENTORSHIP_ADMIN', 'LEADER', 'MENTOR', 'VIEWER'];
const MAX_PENDING_ANALYTICS_CALLS = 50;
const pendingAnalyticsCalls: Array<() => void> = [];

declare global {
  interface Window {
    dataLayer?: unknown[];
    gtag?: (...args: unknown[]) => void;
  }
}

export function getGaMeasurementId(): string {
  return (process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID ?? '').trim();
}

export function isValidMeasurementId(measurementId: string): boolean {
  return GA_MEASUREMENT_ID_PATTERN.test(measurementId);
}

export function isLocalHostname(hostname: string): boolean {
  const normalized = hostname.trim().toLowerCase();
  return normalized === '' || LOCAL_HOSTNAMES.has(normalized) || normalized.endsWith('.local');
}

export function isAnalyticsEnabled(hostname?: string): boolean {
  const measurementId = getGaMeasurementId();
  if (!isValidMeasurementId(measurementId)) {
    return false;
  }

  if (process.env.NODE_ENV === 'test') {
    return false;
  }

  if ((process.env.NEXT_PUBLIC_GA_FORCE_ENABLE ?? '').trim() === 'true') {
    return true;
  }

  if (process.env.NODE_ENV !== 'production') {
    return false;
  }

  const vercelEnv = (process.env.NEXT_PUBLIC_VERCEL_ENV ?? '').trim();
  if (vercelEnv !== '' && vercelEnv !== 'production') {
    return false;
  }

  if (hostname !== undefined || typeof window !== 'undefined') {
    const resolvedHostname = hostname ?? window.location.hostname;
    if (isLocalHostname(resolvedHostname)) {
      return false;
    }
  }

  return true;
}

export function getStoredConsent(): AnalyticsConsent | null {
  if (typeof window === 'undefined') {
    return null;
  }

  try {
    const value = window.localStorage.getItem(CONSENT_STORAGE_KEY);
    if (value === 'granted' || value === 'denied') {
      return value;
    }
    return null;
  } catch {
    return null;
  }
}

export function setStoredConsent(consent: AnalyticsConsent): void {
  if (typeof window === 'undefined') {
    return;
  }

  try {
    window.localStorage.setItem(CONSENT_STORAGE_KEY, consent);
  } catch {
    return;
  }
}

export function sanitizePagePath(url: string): string {
  const pathWithoutQuery = url.split('?')[0].split('#')[0];
  return pathWithoutQuery || '/';
}

export function isSensitiveRoute(url: string): boolean {
  return SENSITIVE_ROUTES.has(sanitizePagePath(url));
}

export function trackPageView(url: string, measurementId: string = getGaMeasurementId()): void {
  if (
    typeof window === 'undefined' ||
    typeof window.gtag !== 'function' ||
    !isValidMeasurementId(measurementId) ||
    isSensitiveRoute(url)
  ) {
    return;
  }

  const sanitizedPath = sanitizePagePath(url);
  const sanitizedLocation = `${window.location.origin}${sanitizedPath}`;
  window.gtag('set', {
    page_path: sanitizedPath,
    page_location: sanitizedLocation,
    page_title: document.title,
  });
  window.gtag('event', 'page_view', {
    send_to: measurementId,
    page_path: sanitizedPath,
    page_location: sanitizedLocation,
    page_title: document.title,
  });
}

export function getPrimaryRole(roles: string[]): string {
  const normalized = roles.map((role) => role.trim().toUpperCase()).filter(Boolean);
  for (const preferred of ROLE_PRIORITY) {
    if (normalized.includes(preferred)) {
      return preferred;
    }
  }
  return normalized[0] ?? 'ANONYMOUS';
}

export function normalizeEndpointGroup(path: string): string {
  const withoutQuery = sanitizePagePath(path);
  return withoutQuery
    .replace(/\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}(?=\/|$)/gi, '/:id')
    .replace(/\/\d+(?=\/|$)/g, '/:id');
}

export function flushPendingAnalytics(): void {
  if (
    typeof window === 'undefined' ||
    typeof window.gtag !== 'function' ||
    isSensitiveRoute(window.location.pathname)
  ) {
    return;
  }

  while (pendingAnalyticsCalls.length > 0) {
    const call = pendingAnalyticsCalls.shift();
    call?.();
  }
}

export function clearPendingAnalytics(): void {
  pendingAnalyticsCalls.length = 0;
}

function enqueueOrDispatch(dispatch: () => void): void {
  if (typeof window.gtag === 'function') {
    dispatch();
    return;
  }

  if (
    isAnalyticsEnabled() &&
    getStoredConsent() === 'granted' &&
    pendingAnalyticsCalls.length < MAX_PENDING_ANALYTICS_CALLS
  ) {
    pendingAnalyticsCalls.push(dispatch);
  }
}

export function setAnalyticsUserRole(
  roles: string[],
  measurementId: string = getGaMeasurementId()
): void {
  if (
    typeof window === 'undefined' ||
    !isValidMeasurementId(measurementId) ||
    isSensitiveRoute(window.location.pathname)
  ) {
    return;
  }

  const primaryRole = getPrimaryRole(roles);
  enqueueOrDispatch(() => {
    window.gtag?.('set', 'user_properties', {
      user_role: primaryRole,
    });
  });
}

export function trackEvent(
  eventName: string,
  params: AnalyticsEventParams = {},
  measurementId: string = getGaMeasurementId()
): void {
  const normalizedEventName = eventName.trim();
  if (
    typeof window === 'undefined' ||
    !normalizedEventName ||
    !isValidMeasurementId(measurementId) ||
    isSensitiveRoute(window.location.pathname)
  ) {
    return;
  }

  const sanitizedParams: Record<string, string | number | boolean> = {};
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== '') {
      sanitizedParams[key] = value;
    }
  });

  enqueueOrDispatch(() => {
    window.gtag?.('event', normalizedEventName, {
      send_to: measurementId,
      ...sanitizedParams,
    });
  });
}
