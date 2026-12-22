import '@testing-library/jest-dom';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import mockRouter from 'next-router-mock';
import RouteGuard from '@/components/RouteGuard';
import * as AuthProvider from '@/components/AuthProvider';

jest.mock('next/router', () => jest.requireActual('next-router-mock'));
jest.mock('@/components/AuthProvider');

const mockUseAuth = AuthProvider.useAuth as jest.Mock;

function renderAt(
  url: string,
  auth: {
    token: string | null;
    roles: string[];
    authReady: boolean;
    authError?: boolean;
    retryAuth?: jest.Mock;
  }
) {
  mockRouter.setCurrentUrl(url);
  mockUseAuth.mockReturnValue({
    authError: false,
    retryAuth: jest.fn(),
    ...auth,
    member: null,
    login: jest.fn(),
    logout: jest.fn(),
  });
  render(
    <RouteGuard>
      <div>page content</div>
    </RouteGuard>
  );
}

describe('RouteGuard', () => {
  beforeEach(() => jest.clearAllMocks());

  it('Given a mentor, when opening /admin/members by URL, then the page is not rendered and access is denied', () => {
    renderAt('/admin/members', { token: 'tok', roles: ['MENTOR'], authReady: true });

    expect(screen.queryByText('page content')).not.toBeInTheDocument();
    expect(screen.getByText(/403/)).toBeInTheDocument();
  });

  it('Given a mentorship admin, when opening /admin/users by URL, then access is denied', () => {
    renderAt('/admin/users', {
      token: 'tok',
      roles: ['MENTORSHIP_ADMIN', 'VIEWER'],
      authReady: true,
    });

    expect(screen.queryByText('page content')).not.toBeInTheDocument();
    expect(screen.getByText(/403/)).toBeInTheDocument();
  });

  it('Given an admin, when opening /admin/users, then the page is rendered', () => {
    renderAt('/admin/users', { token: 'tok', roles: ['ADMIN'], authReady: true });

    expect(screen.getByText('page content')).toBeInTheDocument();
  });

  it('Given the session is still loading, when opening an admin page, then neither the page nor a denial is shown', () => {
    renderAt('/admin/members', { token: 'tok', roles: [], authReady: false });

    expect(screen.queryByText('page content')).not.toBeInTheDocument();
    expect(screen.queryByText(/403/)).not.toBeInTheDocument();
    expect(screen.getByLabelText('Checking access')).toBeInTheDocument();
  });

  it('Given no session, when opening an admin page, then the user is redirected to login', async () => {
    renderAt('/admin/members', { token: null, roles: [], authReady: true });

    await waitFor(() => expect(mockRouter).toMatchObject({ asPath: '/login' }));
  });

  it('Given no session, when opening a public page, then the page is rendered', () => {
    renderAt('/login', { token: null, roles: [], authReady: false });

    expect(screen.getByText('page content')).toBeInTheDocument();
  });

  it('Given session verification failed with a transient error, when opening an admin page, then a retryable error is shown instead of 403', async () => {
    const user = userEvent.setup();
    const retryAuth = jest.fn();
    renderAt('/admin/users', {
      token: 'tok',
      roles: [],
      authReady: true,
      authError: true,
      retryAuth,
    });

    expect(screen.queryByText('page content')).not.toBeInTheDocument();
    expect(screen.queryByText(/403/)).not.toBeInTheDocument();
    expect(screen.getByText(/unable to verify session/i)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /try again/i }));
    expect(retryAuth).toHaveBeenCalledTimes(1);
  });
});
