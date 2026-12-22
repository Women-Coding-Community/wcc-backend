import {
  clearPendingAnalytics,
  CONSENT_STORAGE_KEY,
  flushPendingAnalytics,
  getGaMeasurementId,
  getPrimaryRole,
  getStoredConsent,
  isAnalyticsEnabled,
  isLocalHostname,
  isSensitiveRoute,
  isValidMeasurementId,
  normalizeEndpointGroup,
  sanitizePagePath,
  setAnalyticsUserRole,
  setStoredConsent,
  trackEvent,
  trackPageView,
} from '@/lib/analytics';

describe('admin analytics utilities', () => {
  const originalEnv = process.env;

  beforeEach(() => {
    process.env = { ...originalEnv };
    delete process.env.NEXT_PUBLIC_GA_FORCE_ENABLE;
    delete process.env.NEXT_PUBLIC_VERCEL_ENV;
    window.localStorage.clear();
    clearPendingAnalytics();
    delete window.gtag;
    document.title = '';
  });

  afterAll(() => {
    process.env = originalEnv;
  });

  describe('getGaMeasurementId & isValidMeasurementId', () => {
    it('returns trimmed measurement ID when configured', () => {
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = '  G-ADMIN12345  ';
      expect(getGaMeasurementId()).toBe('G-ADMIN12345');
    });

    it('returns empty string when unset', () => {
      delete process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID;
      expect(getGaMeasurementId()).toBe('');
    });

    it('validates GA4 measurement IDs strictly', () => {
      expect(isValidMeasurementId('G-ADMIN12345')).toBe(true);
      expect(isValidMeasurementId('')).toBe(false);
      expect(isValidMeasurementId('UA-12345-1')).toBe(false);
      expect(isValidMeasurementId("G-123';alert(1)//")).toBe(false);
    });
  });

  describe('isLocalHostname', () => {
    it('identifies local hostnames', () => {
      expect(isLocalHostname('localhost')).toBe(true);
      expect(isLocalHostname('127.0.0.1')).toBe(true);
      expect(isLocalHostname('::1')).toBe(true);
      expect(isLocalHostname('[::1]')).toBe(true);
      expect(isLocalHostname('0.0.0.0')).toBe(true);
      expect(isLocalHostname('admin.local')).toBe(true);
      expect(isLocalHostname('')).toBe(true);
    });

    it('returns false for production hostnames', () => {
      expect(isLocalHostname('wcc-admin.vercel.app')).toBe(false);
    });
  });

  describe('isAnalyticsEnabled', () => {
    const setNodeEnv = (value: string) => {
      Object.defineProperty(process.env, 'NODE_ENV', {
        value,
        configurable: true,
        writable: true,
      });
    };

    it('returns false when measurement ID is missing', () => {
      setNodeEnv('production');
      delete process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID;
      expect(isAnalyticsEnabled('wcc-admin.vercel.app')).toBe(false);
    });

    it('returns false in development and test environments', () => {
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = 'G-ADMIN12345';

      setNodeEnv('development');
      expect(isAnalyticsEnabled('wcc-admin.vercel.app')).toBe(false);

      setNodeEnv('test');
      expect(isAnalyticsEnabled('wcc-admin.vercel.app')).toBe(false);
    });

    it('returns false in Vercel preview and development environments', () => {
      setNodeEnv('production');
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = 'G-ADMIN12345';

      process.env.NEXT_PUBLIC_VERCEL_ENV = 'preview';
      expect(isAnalyticsEnabled('wcc-admin-preview.vercel.app')).toBe(false);

      process.env.NEXT_PUBLIC_VERCEL_ENV = 'development';
      expect(isAnalyticsEnabled('wcc-admin-dev.vercel.app')).toBe(false);
    });

    it('returns false on localhost, IPv6 loopback, and empty hostname in production mode', () => {
      setNodeEnv('production');
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = 'G-ADMIN12345';
      process.env.NEXT_PUBLIC_VERCEL_ENV = 'production';
      expect(isAnalyticsEnabled('localhost')).toBe(false);
      expect(isAnalyticsEnabled('[::1]')).toBe(false);
      expect(isAnalyticsEnabled('')).toBe(false);
    });

    it('returns true in production with valid ID and production hostname', () => {
      setNodeEnv('production');
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = 'G-ADMIN12345';
      process.env.NEXT_PUBLIC_VERCEL_ENV = 'production';
      expect(isAnalyticsEnabled('wcc-admin.vercel.app')).toBe(true);
    });

    it('allows local testing when NEXT_PUBLIC_GA_FORCE_ENABLE is true with a valid ID', () => {
      setNodeEnv('development');
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = 'G-ADMIN12345';
      process.env.NEXT_PUBLIC_GA_FORCE_ENABLE = 'true';
      expect(isAnalyticsEnabled('localhost')).toBe(true);
    });

    it('stays disabled in test environment even when NEXT_PUBLIC_GA_FORCE_ENABLE is true', () => {
      setNodeEnv('test');
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = 'G-ADMIN12345';
      process.env.NEXT_PUBLIC_GA_FORCE_ENABLE = 'true';
      expect(isAnalyticsEnabled('wcc-admin.vercel.app')).toBe(false);
    });

    it('stays disabled when NEXT_PUBLIC_GA_FORCE_ENABLE is true but ID is missing', () => {
      setNodeEnv('development');
      delete process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID;
      process.env.NEXT_PUBLIC_GA_FORCE_ENABLE = 'true';
      expect(isAnalyticsEnabled('localhost')).toBe(false);
    });
  });

  describe('consent persistence', () => {
    it('returns null when no consent has been stored', () => {
      expect(getStoredConsent()).toBeNull();
    });

    it('persists and reads granted and denied consent values', () => {
      setStoredConsent('granted');
      expect(window.localStorage.getItem(CONSENT_STORAGE_KEY)).toBe('granted');
      expect(getStoredConsent()).toBe('granted');

      setStoredConsent('denied');
      expect(window.localStorage.getItem(CONSENT_STORAGE_KEY)).toBe('denied');
      expect(getStoredConsent()).toBe('denied');
    });

    it('ignores unexpected string values like "false" or "true"', () => {
      window.localStorage.setItem(CONSENT_STORAGE_KEY, 'false');
      expect(getStoredConsent()).toBeNull();

      window.localStorage.setItem(CONSENT_STORAGE_KEY, 'true');
      expect(getStoredConsent()).toBeNull();
    });

    it('handles localStorage errors safely', () => {
      const getItemSpy = jest.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
        throw new Error('Storage unavailable');
      });
      const setItemSpy = jest.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
        throw new Error('Storage unavailable');
      });

      expect(getStoredConsent()).toBeNull();
      expect(() => setStoredConsent('granted')).not.toThrow();

      getItemSpy.mockRestore();
      setItemSpy.mockRestore();
    });
  });

  describe('sanitizePagePath, isSensitiveRoute & trackPageView', () => {
    it('strips sensitive query parameters like password reset tokens', () => {
      expect(sanitizePagePath('/reset-password?token=secret-token-123#form')).toBe(
        '/reset-password'
      );
      expect(sanitizePagePath('/admin/mentors')).toBe('/admin/mentors');
      expect(sanitizePagePath('?token=secret')).toBe('/');
    });

    it('identifies sensitive routes such as password reset', () => {
      expect(isSensitiveRoute('/reset-password')).toBe(true);
      expect(isSensitiveRoute('/reset-password?token=secret-token-123')).toBe(true);
      expect(isSensitiveRoute('/admin/mentors')).toBe(false);
    });

    it('sends sanitized page context and page_view event via window.gtag for non-sensitive routes', () => {
      const gtagMock = jest.fn();
      window.gtag = gtagMock;
      document.title = 'WCC Admin';

      trackPageView('/admin/mentors?status=active', 'G-ADMIN12345');

      expect(gtagMock).toHaveBeenCalledTimes(2);
      expect(gtagMock).toHaveBeenNthCalledWith(1, 'set', {
        page_path: '/admin/mentors',
        page_location: `${window.location.origin}/admin/mentors`,
        page_title: 'WCC Admin',
      });
      expect(gtagMock).toHaveBeenNthCalledWith(2, 'event', 'page_view', {
        send_to: 'G-ADMIN12345',
        page_path: '/admin/mentors',
        page_location: `${window.location.origin}/admin/mentors`,
        page_title: 'WCC Admin',
      });
    });

    it('skips tracking on sensitive routes like /reset-password', () => {
      const gtagMock = jest.fn();
      window.gtag = gtagMock;

      trackPageView('/reset-password?token=secret-token-123', 'G-ADMIN12345');

      expect(gtagMock).not.toHaveBeenCalled();
    });

    it('does nothing when window.gtag is unavailable or ID is invalid', () => {
      expect(() => trackPageView('/admin', 'G-ADMIN12345')).not.toThrow();

      const gtagMock = jest.fn();
      window.gtag = gtagMock;
      trackPageView('/admin', '');
      expect(gtagMock).not.toHaveBeenCalled();
    });
  });

  describe('getPrimaryRole, normalizeEndpointGroup, setAnalyticsUserRole & trackEvent', () => {
    it('selects highest-priority role without exposing PII', () => {
      expect(getPrimaryRole(['MENTOR', 'ADMIN'])).toBe('ADMIN');
      expect(getPrimaryRole(['LEADER', 'MENTORSHIP_ADMIN'])).toBe('MENTORSHIP_ADMIN');
      expect(getPrimaryRole(['mentor'])).toBe('MENTOR');
      expect(getPrimaryRole([])).toBe('ANONYMOUS');
    });

    it('normalizes numeric and UUID path segments and strips query strings', () => {
      expect(normalizeEndpointGroup('/api/platform/v1/mentors/42/approve?foo=bar')).toBe(
        '/api/platform/v1/mentors/:id/approve'
      );
      expect(
        normalizeEndpointGroup('/api/platform/v1/items/550e8400-e29b-41d4-a716-446655440000')
      ).toBe('/api/platform/v1/items/:id');
    });

    it('sets user_role user property via gtag', () => {
      const gtagMock = jest.fn();
      window.gtag = gtagMock;

      setAnalyticsUserRole(['MENTOR', 'LEADER'], 'G-ADMIN12345');

      expect(gtagMock).toHaveBeenCalledWith('set', 'user_properties', {
        user_role: 'LEADER',
      });
    });

    it('sends sanitized custom events and preserves falsy values like 0 and false', () => {
      const gtagMock = jest.fn();
      window.gtag = gtagMock;

      trackEvent(
        'admin_api_error',
        {
          endpoint_group: '/api/platform/v1/mentors/:id',
          http_status: 403,
          retries: 0,
          empty: '',
          missing: undefined,
        },
        'G-ADMIN12345'
      );

      expect(gtagMock).toHaveBeenCalledWith('event', 'admin_api_error', {
        send_to: 'G-ADMIN12345',
        endpoint_group: '/api/platform/v1/mentors/:id',
        http_status: 403,
        retries: 0,
      });
    });

    it('blocks custom events and user role updates on /reset-password', () => {
      const gtagMock = jest.fn();
      window.gtag = gtagMock;
      window.history.pushState({}, '', '/reset-password?token=secret');

      setAnalyticsUserRole(['ADMIN'], 'G-ADMIN12345');
      trackEvent('admin_login', { status: 'failure' }, 'G-ADMIN12345');

      expect(gtagMock).not.toHaveBeenCalled();
      window.history.pushState({}, '', '/admin');
    });

    it('queues early role and custom events after consent and flushes once gtag is ready', () => {
      Object.defineProperty(process.env, 'NODE_ENV', {
        value: 'development',
        configurable: true,
        writable: true,
      });
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = 'G-ADMIN12345';
      process.env.NEXT_PUBLIC_GA_FORCE_ENABLE = 'true';
      setStoredConsent('granted');

      setAnalyticsUserRole(['ADMIN'], 'G-ADMIN12345');
      trackEvent('admin_login', { status: 'success', user_role: 'ADMIN' }, 'G-ADMIN12345');

      const gtagMock = jest.fn();
      window.gtag = gtagMock;
      flushPendingAnalytics();

      expect(gtagMock).toHaveBeenNthCalledWith(1, 'set', 'user_properties', {
        user_role: 'ADMIN',
      });
      expect(gtagMock).toHaveBeenNthCalledWith(2, 'event', 'admin_login', {
        send_to: 'G-ADMIN12345',
        status: 'success',
        user_role: 'ADMIN',
      });
    });

    it('never queues or flushes early events before consent is granted', () => {
      Object.defineProperty(process.env, 'NODE_ENV', {
        value: 'development',
        configurable: true,
        writable: true,
      });
      process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID = 'G-ADMIN12345';
      process.env.NEXT_PUBLIC_GA_FORCE_ENABLE = 'true';

      setAnalyticsUserRole(['ADMIN'], 'G-ADMIN12345');
      trackEvent('admin_login', { status: 'success' }, 'G-ADMIN12345');

      const gtagMock = jest.fn();
      window.gtag = gtagMock;
      flushPendingAnalytics();

      expect(gtagMock).not.toHaveBeenCalled();
    });
  });
});
