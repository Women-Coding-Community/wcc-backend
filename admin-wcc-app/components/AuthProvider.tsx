'use client';
import React, {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react';
import { useRouter } from 'next/router';
import { apiFetch, getErrorStatus } from '@/lib/api';
import { getPrimaryRole, setAnalyticsUserRole, trackEvent } from '@/lib/analytics';
import {
  clearToken,
  getStoredToken,
  isTokenExpired,
  storeToken,
  storeTokenExpiry,
} from '@/lib/auth';

/** Pages that must stay reachable without a session, so a stale token must not redirect away from them. */
const PUBLIC_ROUTES = ['/login', '/reset-password'];

interface Member {
  id?: string;
  fullName: string;
  roles?: string;
}

export type AuthContextType = {
  token: string | null;
  member: Member | null;
  roles: string[];
  /** False until the stored session has been checked, so route guards do not decide on stale roles. */
  authReady: boolean;
  /** True when verifying the stored session failed with a non-401 error (e.g. network/500). */
  authError: boolean;
  retryAuth: () => void;
  login: (email: string, password: string) => Promise<void>;
  logout: () => void;
};

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [member, setMember] = useState<Member | null>(null);
  const [token, setToken] = useState<string | null>(null);
  const [roles, setRoles] = useState<string[]>([]);
  const [authReady, setAuthReady] = useState(false);
  const [authError, setAuthError] = useState(false);
  const router = useRouter();
  const routerRef = useRef(router);
  routerRef.current = router;

  const loadCurrentUser = useCallback(() => {
    const storedToken = getStoredToken();
    if (storedToken && !isTokenExpired(storedToken)) {
      setToken(storedToken);
      setAuthReady(false);
      setAuthError(false);

      apiFetch<{ roles: string[]; member: Member }>(`/api/auth/me`, { token: storedToken })
        .then((data) => {
          if (getStoredToken() !== storedToken) return; // a newer login or logout replaced the token
          setRoles(data.roles);
          setMember(data.member);
          setAnalyticsUserRole(data.roles);
          setAuthReady(true);
        })
        .catch((error: unknown) => {
          if (getStoredToken() !== storedToken) return; // a newer login or logout replaced the token
          if (getErrorStatus(error) === 401) {
            trackEvent('session_expired');
            setAnalyticsUserRole([]);
            clearToken();
            setToken(null);
            setAuthReady(true);
            if (!PUBLIC_ROUTES.includes(routerRef.current.pathname)) {
              routerRef.current.replace('/login');
            }
            return;
          }
          console.error('Failed to load the current user', error);
          setAuthError(true);
          setAuthReady(true);
        });
    } else {
      clearToken();
      setToken(null);
      setAuthError(false);
      setAuthReady(true);
    }
  }, []);

  useEffect(() => {
    loadCurrentUser();
  }, [loadCurrentUser]);

  const login = useCallback(
    async (email: string, password: string) => {
      const res = await apiFetch<{
        member: Member;
        token: string;
        roles: string[];
        expiresAt?: string;
      }>(`/api/auth/login`, {
        method: 'POST',
        body: { email, password },
      });

      storeToken(res.token);
      storeTokenExpiry(res.expiresAt);

      setToken(res.token);
      setRoles(res.roles);
      setMember(res.member);
      setAuthError(false);
      setAuthReady(true);
      setAnalyticsUserRole(res.roles);
      trackEvent('admin_login', {
        status: 'success',
        user_role: getPrimaryRole(res.roles),
      });

      await router.push('/admin');
    },
    [router]
  );

  const logout = useCallback(() => {
    trackEvent('admin_logout');
    setAnalyticsUserRole([]);
    clearToken();

    setToken(null);
    setRoles([]);
    setMember(null);
    setAuthError(false);
    setAuthReady(true);

    router.push('/login');
  }, [router]);

  const value = useMemo(
    () => ({
      token,
      member,
      roles,
      authReady,
      authError,
      retryAuth: loadCurrentUser,
      login,
      logout,
    }),
    [login, logout, loadCurrentUser, member, token, roles, authReady, authError]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
