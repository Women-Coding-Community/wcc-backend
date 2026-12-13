import '@testing-library/jest-dom';
import { render, waitFor } from '@testing-library/react';
import mockRouter from 'next-router-mock';
import { AuthProvider } from '@/components/AuthProvider';
import { apiFetch } from '@/lib/api';
import * as auth from '@/lib/auth';

jest.mock('next/router', () => jest.requireActual('next-router-mock'));
jest.mock('@/lib/api', () => ({ ...jest.requireActual('@/lib/api'), apiFetch: jest.fn() }));
jest.mock('@/lib/auth');

const mockApiFetch = apiFetch as jest.Mock;
const mockGetStoredToken = auth.getStoredToken as jest.Mock;
const mockIsTokenExpired = auth.isTokenExpired as jest.Mock;
const mockClearToken = auth.clearToken as jest.Mock;

const httpError = (status: number, message: string) =>
  Object.assign(new Error(message), { status });

describe('AuthProvider', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.spyOn(console, 'error').mockImplementation(() => {});
    mockRouter.setCurrentUrl('/admin/mentees');
  });

  afterEach(() => {
    jest.restoreAllMocks();
  });

  describe('Given a stored token that the server rejects', () => {
    it('when /api/auth/me returns 401, then the token is cleared and the user is redirected to login', async () => {
      mockGetStoredToken.mockReturnValue('revoked-token');
      mockIsTokenExpired.mockReturnValue(false);
      mockApiFetch.mockRejectedValue(httpError(401, '401 Unauthorized'));

      render(
        <AuthProvider>
          <div>child</div>
        </AuthProvider>
      );

      await waitFor(() => {
        expect(mockClearToken).toHaveBeenCalled();
        expect(mockRouter).toMatchObject({ asPath: '/login' });
      });
    });
  });

  describe('Given a stored token that the server rejects on a public page', () => {
    it('when /api/auth/me returns 401 on reset-password, then the token is cleared and the user is not redirected', async () => {
      mockRouter.setCurrentUrl('/reset-password?token=reset-link-token');
      mockGetStoredToken.mockReturnValue('revoked-token');
      mockIsTokenExpired.mockReturnValue(false);
      mockApiFetch.mockRejectedValue(httpError(401, '401 Unauthorized'));

      render(
        <AuthProvider>
          <div>child</div>
        </AuthProvider>
      );

      await waitFor(() => {
        expect(mockClearToken).toHaveBeenCalled();
      });
      expect(mockRouter).toMatchObject({ asPath: '/reset-password?token=reset-link-token' });
    });
  });

  describe('Given a stored token and the backend is unavailable', () => {
    it('when /api/auth/me returns 500, then the token is kept and the user is not redirected', async () => {
      mockGetStoredToken.mockReturnValue('valid-token');
      mockIsTokenExpired.mockReturnValue(false);
      mockApiFetch.mockRejectedValue(httpError(500, '500 Internal Server Error'));

      render(
        <AuthProvider>
          <div>child</div>
        </AuthProvider>
      );

      await waitFor(() => {
        expect(console.error).toHaveBeenCalled();
      });
      expect(mockClearToken).not.toHaveBeenCalled();
      expect(mockRouter).toMatchObject({ asPath: '/admin/mentees' });
    });

    it('when the network request fails, then the token is kept and the user is not redirected', async () => {
      mockGetStoredToken.mockReturnValue('valid-token');
      mockIsTokenExpired.mockReturnValue(false);
      mockApiFetch.mockRejectedValue(new TypeError('Failed to fetch'));

      render(
        <AuthProvider>
          <div>child</div>
        </AuthProvider>
      );

      await waitFor(() => {
        expect(console.error).toHaveBeenCalled();
      });
      expect(mockClearToken).not.toHaveBeenCalled();
      expect(mockRouter).toMatchObject({ asPath: '/admin/mentees' });
    });
  });
});
