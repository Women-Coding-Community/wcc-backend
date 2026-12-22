import React, { useEffect, useRef, useState } from 'react';
import { useRouter } from 'next/router';
import Script from 'next/script';
import {
  AnalyticsConsent,
  flushPendingAnalytics,
  GA_READY_EVENT,
  getGaMeasurementId,
  getStoredConsent,
  isAnalyticsEnabled,
  isSensitiveRoute,
  sanitizePagePath,
  setStoredConsent,
  trackPageView,
} from '@/lib/analytics';
import { CookieConsentBanner } from '@/components/CookieConsentBanner';

type ConsentState = AnalyticsConsent | 'undecided' | 'disabled';

export const GoogleAnalytics: React.FC = () => {
  const router = useRouter();
  const [consent, setConsent] = useState<ConsentState>('disabled');
  const [measurementId, setMeasurementId] = useState<string>('');
  const lastTrackedPathRef = useRef<string>('');

  useEffect(() => {
    if (!isAnalyticsEnabled()) {
      setConsent('disabled');
      setMeasurementId('');
      return;
    }

    setMeasurementId(getGaMeasurementId());
    const stored = getStoredConsent();
    setConsent(stored ?? 'undecided');
  }, []);

  useEffect(() => {
    if (consent !== 'granted' || !measurementId) {
      return undefined;
    }

    lastTrackedPathRef.current = sanitizePagePath(window.location.pathname);

    const handleGaReady = () => {
      flushPendingAnalytics();
    };

    window.addEventListener(GA_READY_EVENT, handleGaReady);
    flushPendingAnalytics();

    const handleRouteChange = (url: string) => {
      const nextPath = sanitizePagePath(url);
      if (nextPath === lastTrackedPathRef.current) {
        return;
      }
      lastTrackedPathRef.current = nextPath;
      trackPageView(url, measurementId);
    };

    router.events.on('routeChangeComplete', handleRouteChange);
    return () => {
      window.removeEventListener(GA_READY_EVENT, handleGaReady);
      router.events.off('routeChangeComplete', handleRouteChange);
    };
  }, [consent, measurementId, router.events]);

  const handleAccept = () => {
    setStoredConsent('granted');
    setConsent('granted');
  };

  const handleReject = () => {
    setStoredConsent('denied');
    setConsent('denied');
  };

  if (consent === 'disabled' || !measurementId || isSensitiveRoute(router.pathname)) {
    return null;
  }

  if (consent === 'undecided') {
    return <CookieConsentBanner onAccept={handleAccept} onReject={handleReject} />;
  }

  if (consent !== 'granted') {
    return null;
  }

  const serializedMeasurementId = JSON.stringify(measurementId);

  return (
    <>
      <Script id="google-analytics-init" strategy="afterInteractive">
        {`window.dataLayer = window.dataLayer || [];
function gtag(){window.dataLayer.push(arguments);}
window.gtag = gtag;
gtag('consent', 'default', { analytics_storage: 'denied', ad_storage: 'denied', ad_user_data: 'denied', ad_personalization: 'denied' });
gtag('consent', 'update', { analytics_storage: 'granted' });
gtag('js', new Date());
gtag('config', ${serializedMeasurementId}, { send_page_view: false, page_path: window.location.pathname, page_location: window.location.origin + window.location.pathname });
gtag('event', 'page_view', { send_to: ${serializedMeasurementId}, page_path: window.location.pathname, page_location: window.location.origin + window.location.pathname, page_title: document.title });
window.dispatchEvent(new Event(${JSON.stringify(GA_READY_EVENT)}));`}
      </Script>
      <Script
        id="google-analytics-src"
        src={`https://www.googletagmanager.com/gtag/js?id=${encodeURIComponent(measurementId)}`}
        strategy="afterInteractive"
      />
    </>
  );
};
