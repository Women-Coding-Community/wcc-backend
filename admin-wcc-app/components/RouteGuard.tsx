import React, { useEffect } from 'react';
import { useRouter } from 'next/router';
import Link from 'next/link';
import { Box, Button, CircularProgress, Paper, Typography } from '@mui/material';
import { useAuth } from '@/components/AuthProvider';
import { canAccessRoute, isProtectedRoute } from '@/lib/access';

/** Shown in place of a page the signed-in user is not allowed to open. */
function AccessDenied() {
  return (
    <Box sx={{ display: 'flex', justifyContent: 'center', mt: 8, px: 2 }}>
      <Paper sx={{ p: 4, maxWidth: 480, textAlign: 'center' }}>
        <Typography variant="h5" component="h1" gutterBottom>
          403 – Access denied
        </Typography>
        <Typography color="text.secondary" sx={{ mb: 3 }}>
          You do not have permission to view this page.
        </Typography>
        <Button component={Link} href="/admin" variant="contained">
          Back to home
        </Button>
      </Paper>
    </Box>
  );
}

/** Shown when session verification fails due to a transient backend or network error. */
function SessionError({ onRetry }: { onRetry: () => void }) {
  return (
    <Box sx={{ display: 'flex', justifyContent: 'center', mt: 8, px: 2 }}>
      <Paper sx={{ p: 4, maxWidth: 480, textAlign: 'center' }}>
        <Typography variant="h5" component="h1" gutterBottom>
          Unable to verify session
        </Typography>
        <Typography color="text.secondary" sx={{ mb: 3 }}>
          We could not confirm your permissions right now. Please try again.
        </Typography>
        <Button onClick={onRetry} variant="contained">
          Try again
        </Button>
      </Paper>
    </Box>
  );
}

/**
 * Enforces route-level access for the admin area. A page is rendered only once the session has
 * been checked and the user holds one of the roles allowed for the route, so a restricted page
 * never mounts (and never calls its APIs) for a user who opened it by typing its URL.
 */
export default function RouteGuard({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const { token, roles, authReady, authError, retryAuth } = useAuth();
  const isProtected = isProtectedRoute(router.pathname);
  const signedOut = isProtected && authReady && !token;

  useEffect(() => {
    if (signedOut) router.replace('/login');
  }, [signedOut, router]);

  if (!isProtected) return <>{children}</>;

  if (!authReady || signedOut) {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', mt: 8 }}>
        <CircularProgress aria-label="Checking access" />
      </Box>
    );
  }

  if (authError) return <SessionError onRetry={retryAuth} />;

  if (!canAccessRoute(router.pathname, roles)) return <AccessDenied />;

  return <>{children}</>;
}
