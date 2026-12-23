import '@testing-library/jest-dom';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import MentorshipAdminPage from '@/pages/admin/mentorship/index';
import * as AuthProvider from '@/components/AuthProvider';
import * as analytics from '@/lib/analytics';
import * as auth from '@/lib/auth';
import { apiFetch } from '@/lib/api';
import mockRouter from 'next-router-mock';

jest.mock('next/router', () => jest.requireActual('next-router-mock'));
jest.mock('@/components/AuthProvider');
jest.mock('@/lib/analytics', () => ({
  trackEvent: jest.fn(),
}));
jest.mock('@/lib/auth');
jest.mock('@/lib/api', () => ({
  apiFetch: jest.fn(),
}));

const mockUseAuth = AuthProvider.useAuth as jest.Mock;
const mockTrackEvent = analytics.trackEvent as jest.Mock;
const mockGetStoredToken = auth.getStoredToken as jest.Mock;
const mockIsTokenExpired = auth.isTokenExpired as jest.Mock;
const mockApiFetch = apiFetch as jest.Mock;

const mentor = {
  id: 3,
  fullName: 'Mentor Mia',
  email: 'mia@wcc.com',
  position: 'Staff Engineer',
};

const mentee = {
  id: 42,
  fullName: 'Jane Doe',
  email: 'jane@wcc.com',
  position: 'Software Engineer',
};

describe('MentorshipAdminPage', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockRouter.setCurrentUrl('/admin/mentorship');
    mockGetStoredToken.mockReturnValue('mock-token');
    mockIsTokenExpired.mockReturnValue(false);
    mockUseAuth.mockReturnValue({
      token: 'mock-token',
      roles: ['ADMIN'],
      member: null,
      logout: jest.fn(),
    });
    mockApiFetch.mockImplementation((path: string) => {
      if (path.includes('/cycles/current')) {
        return Promise.resolve({ cycleId: 7, status: 'OPEN' });
      }
      if (path.includes('/matches/recommendations')) {
        return Promise.resolve({
          matchedMentors: [{ mentor, mentees: [{ mentee, score: 90, applicationStatus: null }] }],
          notMatchedMentors: [],
          notMatchedMentees: [],
        });
      }
      return Promise.resolve(undefined);
    });
  });

  describe('Given an open mentorship cycle with id 7', () => {
    it('when admin matches a mentee, then assign-mentor is called with the resolved cycle id', async () => {
      render(<MentorshipAdminPage />);
      const matchButton = await screen.findByRole('button', { name: 'Match with Jane' });

      await userEvent.click(matchButton);

      await waitFor(() => {
        expect(mockApiFetch).toHaveBeenCalledWith(
          '/api/platform/v1/mentees/42/cycles/7/assign-mentor',
          expect.objectContaining({ method: 'POST' })
        );
      });
      expect(mockTrackEvent).toHaveBeenCalledWith('admin_manual_match', { status: 'success' });
    });

    it('when manual match fails, then tracks admin_manual_match error event', async () => {
      mockApiFetch.mockImplementation((path: string) => {
        if (path.includes('/cycles/current')) {
          return Promise.resolve({ cycleId: 7, status: 'OPEN' });
        }
        if (path.includes('/matches/recommendations')) {
          return Promise.resolve({
            matchedMentors: [{ mentor, mentees: [{ mentee, score: 90, applicationStatus: null }] }],
            notMatchedMentors: [],
            notMatchedMentees: [],
          });
        }
        if (path.includes('/assign-mentor')) {
          return Promise.reject(new Error('Match failed'));
        }
        return Promise.resolve(undefined);
      });

      render(<MentorshipAdminPage />);
      const matchButton = await screen.findByRole('button', { name: 'Match with Jane' });

      await userEvent.click(matchButton);

      expect(await screen.findByText('Match failed')).toBeInTheDocument();
      expect(mockTrackEvent).toHaveBeenCalledWith('admin_manual_match', { status: 'error' });
    });
  });
});
