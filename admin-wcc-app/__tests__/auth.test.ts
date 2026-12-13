import { isTokenExpired } from '@/lib/auth';

const jwt = (payload: object) => `e30.${btoa(JSON.stringify(payload))}.sig`;

describe('isTokenExpired', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('returns false when stored expiresAt is in the future', () => {
    const futureIso = new Date(Date.now() + 3600_000).toISOString();
    localStorage.setItem('wcc_token_expires_at', futureIso);
    expect(isTokenExpired('opaque-token')).toBe(false);
  });

  it('returns true when stored expiresAt is in the past', () => {
    const pastIso = new Date(Date.now() - 3600_000).toISOString();
    localStorage.setItem('wcc_token_expires_at', pastIso);
    expect(isTokenExpired('opaque-token')).toBe(true);
  });

  it('treats non-JWT tokens as expired when no stored expiry', () => {
    expect(isTokenExpired('not-a-jwt')).toBe(true);
  });

  it('treats a JWT without exp as expired when no stored expiry', () => {
    expect(isTokenExpired(jwt({ sub: '1' }))).toBe(true);
  });

  it('returns false for a JWT whose exp is in the future', () => {
    expect(isTokenExpired(jwt({ exp: Math.floor(Date.now() / 1000) + 3600 }))).toBe(false);
  });
});
