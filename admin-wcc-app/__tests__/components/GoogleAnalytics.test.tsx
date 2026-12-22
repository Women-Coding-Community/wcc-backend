import React from 'react';
import { act, fireEvent, render, screen } from '@testing-library/react';
import * as analytics from '@/lib/analytics';
import { GoogleAnalytics } from '@/components/GoogleAnalytics';

type RouteChangeHandler = (url: string) => void;

const routeChangeHandlers = new Set<RouteChangeHandler>();
let mockPathname = '/admin/mentors';

jest.mock('next/router', () => ({
  useRouter: () => ({
    pathname: mockPathname,
    events: {
      on: jest.fn((event: string, handler: RouteChangeHandler) => {
        if (event === 'routeChangeComplete') {
          routeChangeHandlers.add(handler);
        }
      }),
      off: jest.fn((event: string, handler: RouteChangeHandler) => {
        if (event === 'routeChangeComplete') {
          routeChangeHandlers.delete(handler);
        }
      }),
    },
  }),
}));

jest.mock('next/script', () => ({
  __esModule: true,
  default: ({ id, src, children }: { id?: string; src?: string; children?: React.ReactNode }) => (
    <div data-testid={id} data-src={src}>
      {children}
    </div>
  ),
}));

describe('GoogleAnalytics', () => {
  const MEASUREMENT_ID = 'G-ADMIN12345';

  beforeEach(() => {
    mockPathname = '/admin/mentors';
    window.localStorage.clear();
    routeChangeHandlers.clear();
    delete window.gtag;
    jest.restoreAllMocks();
  });

  it('renders nothing when analytics is disabled', () => {
    jest.spyOn(analytics, 'isAnalyticsEnabled').mockReturnValue(false);

    const { container } = render(<GoogleAnalytics />);

    expect(container.firstChild).toBeNull();
    expect(screen.queryByTestId('google-analytics-src')).not.toBeInTheDocument();
  });

  it('shows consent banner and loads no scripts before consent is given', () => {
    jest.spyOn(analytics, 'isAnalyticsEnabled').mockReturnValue(true);
    jest.spyOn(analytics, 'getGaMeasurementId').mockReturnValue(MEASUREMENT_ID);

    render(<GoogleAnalytics />);

    expect(screen.getByRole('complementary', { name: /cookie consent/i })).toBeInTheDocument();
    expect(screen.queryByTestId('google-analytics-src')).not.toBeInTheDocument();
    expect(screen.queryByTestId('google-analytics-init')).not.toBeInTheDocument();
  });

  it('loads GA scripts and tracks sanitized client-side route changes after acceptance', () => {
    jest.spyOn(analytics, 'isAnalyticsEnabled').mockReturnValue(true);
    jest.spyOn(analytics, 'getGaMeasurementId').mockReturnValue(MEASUREMENT_ID);
    const gtagMock = jest.fn();
    window.gtag = gtagMock;

    render(<GoogleAnalytics />);

    fireEvent.click(screen.getByRole('button', { name: 'Accept' }));

    expect(window.localStorage.getItem(analytics.CONSENT_STORAGE_KEY)).toBe('granted');
    expect(
      screen.queryByRole('complementary', { name: /cookie consent/i })
    ).not.toBeInTheDocument();

    const scriptSrc = screen.getByTestId('google-analytics-src');
    expect(scriptSrc).toHaveAttribute(
      'data-src',
      `https://www.googletagmanager.com/gtag/js?id=${MEASUREMENT_ID}`
    );
    const initScript = screen.getByTestId('google-analytics-init');
    expect(initScript).toBeInTheDocument();
    expect(
      initScript.compareDocumentPosition(scriptSrc) & Node.DOCUMENT_POSITION_FOLLOWING
    ).not.toBe(0);
    expect(initScript.textContent).toContain(
      "gtag('consent', 'default', { analytics_storage: 'denied', ad_storage: 'denied', ad_user_data: 'denied', ad_personalization: 'denied' })"
    );
    expect(initScript.textContent).toContain(
      "gtag('consent', 'update', { analytics_storage: 'granted' })"
    );
    expect(initScript.textContent).toContain(
      `gtag('config', "${MEASUREMENT_ID}", { send_page_view: false, page_path: window.location.pathname, page_location: window.location.origin + window.location.pathname })`
    );
    expect(initScript.textContent).toContain("gtag('event', 'page_view'");

    act(() => {
      routeChangeHandlers.forEach((handler) => handler('/admin/mentees?status=pending'));
    });

    expect(gtagMock).toHaveBeenNthCalledWith(1, 'set', {
      page_path: '/admin/mentees',
      page_location: `${window.location.origin}/admin/mentees`,
      page_title: document.title,
    });
    expect(gtagMock).toHaveBeenNthCalledWith(2, 'event', 'page_view', {
      send_to: MEASUREMENT_ID,
      page_path: '/admin/mentees',
      page_location: `${window.location.origin}/admin/mentees`,
      page_title: document.title,
    });

    act(() => {
      routeChangeHandlers.forEach((handler) => handler('/admin/mentees?status=approved'));
    });

    expect(gtagMock).toHaveBeenCalledTimes(2);

    act(() => {
      routeChangeHandlers.forEach((handler) => handler('/reset-password?token=secret-token'));
    });

    expect(gtagMock).toHaveBeenCalledTimes(2);
  });

  it('remembers rejection across visits and never loads GA scripts', () => {
    jest.spyOn(analytics, 'isAnalyticsEnabled').mockReturnValue(true);
    jest.spyOn(analytics, 'getGaMeasurementId').mockReturnValue(MEASUREMENT_ID);
    const gtagMock = jest.fn();
    window.gtag = gtagMock;

    const { unmount } = render(<GoogleAnalytics />);

    fireEvent.click(screen.getByRole('button', { name: 'Reject' }));

    expect(window.localStorage.getItem(analytics.CONSENT_STORAGE_KEY)).toBe('denied');
    expect(screen.queryByTestId('google-analytics-src')).not.toBeInTheDocument();

    act(() => {
      routeChangeHandlers.forEach((handler) => handler('/admin/mentors'));
    });
    expect(gtagMock).not.toHaveBeenCalled();

    unmount();
    render(<GoogleAnalytics />);

    expect(
      screen.queryByRole('complementary', { name: /cookie consent/i })
    ).not.toBeInTheDocument();
    expect(screen.queryByTestId('google-analytics-src')).not.toBeInTheDocument();
  });

  it('loads GA immediately without showing banner when consent was previously granted', () => {
    jest.spyOn(analytics, 'isAnalyticsEnabled').mockReturnValue(true);
    jest.spyOn(analytics, 'getGaMeasurementId').mockReturnValue(MEASUREMENT_ID);
    window.localStorage.setItem(analytics.CONSENT_STORAGE_KEY, 'granted');

    render(<GoogleAnalytics />);

    expect(
      screen.queryByRole('complementary', { name: /cookie consent/i })
    ).not.toBeInTheDocument();
    expect(screen.getByTestId('google-analytics-src')).toBeInTheDocument();
    expect(screen.getByTestId('google-analytics-init')).toBeInTheDocument();
  });

  it('does not load GA or show consent banner on /reset-password even when consent is granted', () => {
    mockPathname = '/reset-password';
    jest.spyOn(analytics, 'isAnalyticsEnabled').mockReturnValue(true);
    jest.spyOn(analytics, 'getGaMeasurementId').mockReturnValue(MEASUREMENT_ID);
    window.localStorage.setItem(analytics.CONSENT_STORAGE_KEY, 'granted');

    const { container } = render(<GoogleAnalytics />);

    expect(container.firstChild).toBeNull();
    expect(screen.queryByTestId('google-analytics-src')).not.toBeInTheDocument();
    expect(screen.queryByTestId('google-analytics-init')).not.toBeInTheDocument();
  });
});
