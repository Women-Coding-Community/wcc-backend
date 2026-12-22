'use client';
import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { useRouter } from 'next/router';
import { apiFetch, getErrorStatus } from '@/lib/api';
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
  login: (email: string, password: string) => Promise<void>;
  logout: () => void;
};

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [member, setMember] = useState<Member | null>(null);
  const [token, setToken] = useState<string | null>(null);
  const [roles, setRoles] = useState<string[]>([]);
  const [authReady, setAuthReady] = useState(false);
  const router = useRouter();

  useEffect(() => {
    const token = getStoredToken();
    if (token && !isTokenExpired(token)) {
      setToken(token);

      apiFetch<{ roles: string[]; member: Member }>(`/api/auth/me`, { token: token })
        .then((data) => {
          setRoles(data.roles);
          setMember(data.member);
        })
        .catch((error: unknown) => {
          if (getErrorStatus(error) === 401) {
            if (getStoredToken() !== token) return; // a newer login replaced the token
            clearToken();
            setToken(null);
            if (!PUBLIC_ROUTES.includes(router.pathname)) {
              router.replace('/login');
            }
            return;
          }
          console.error('Failed to load the current user', error);
        })
        .finally(() => setAuthReady(true));
    } else {
      clearToken();
      setAuthReady(true);
    }
  }, []);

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
      setAuthReady(true);

      await router.push('/admin');
    },
    [router]
  );

  const logout = useCallback(() => {
    clearToken();

    setToken(null);
    setRoles([]);
    setMember(null);

    router.push('/login');
  }, [router]);

  const value = useMemo(
    () => ({ token, member, roles, authReady, login, logout }),
    [login, logout, member, token, roles, authReady]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
