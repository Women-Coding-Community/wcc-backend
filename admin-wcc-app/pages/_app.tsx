import * as React from 'react';
import type { AppProps } from 'next/app';
import Head from 'next/head';
import { ThemeProvider, CssBaseline } from '@mui/material';
import theme from '@/theme';
import { AuthProvider } from '@/components/AuthProvider';
import RouteGuard from '@/components/RouteGuard';
import { GoogleAnalytics } from '@/components/GoogleAnalytics';

export default function MyApp({ Component, pageProps }: AppProps) {
  return (
    <React.Fragment>
      <Head>
        <meta name="viewport" content="initial-scale=1, width=device-width" />
        <link rel="icon" href="/favicon.ico" />
        <title>WCC Admin</title>
      </Head>
      <ThemeProvider theme={theme}>
        <CssBaseline />
        <AuthProvider>
          <RouteGuard>
            <Component {...pageProps} />
          </RouteGuard>
        </AuthProvider>
        <GoogleAnalytics />
      </ThemeProvider>
    </React.Fragment>
  );
}
