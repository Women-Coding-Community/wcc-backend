import '@testing-library/jest-dom';
import { render, screen } from '@testing-library/react';
import mockRouter from 'next-router-mock';
import MembersPage from '@/pages/admin/members';
import * as AuthProvider from '@/components/AuthProvider';
import * as api from '@/lib/api';
import * as auth from '@/lib/auth';

jest.mock('next/router', () => jest.requireActual('next-router-mock'));
jest.mock('@/components/AdminLayout', () => ({
  __esModule: true,
  default: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));
jest.mock('@/components/AuthProvider');
jest.mock('@/lib/api', () => ({ ...jest.requireActual('@/lib/api'), apiFetch: jest.fn() }));
jest.mock('@/lib/auth');

const mockUseAuth = AuthProvider.useAuth as jest.Mock;
const mockApiFetch = api.apiFetch as jest.Mock;

const member = { id: 1, fullName: 'Jane Doe', email: 'jane@wcc.com' };

function renderAs(roles: string[]) {
  mockUseAuth.mockReturnValue({ token: 'tok', roles, authReady: true, member: null });
  render(<MembersPage />);
}

describe('MembersPage', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockRouter.setCurrentUrl('/admin/members');
    (auth.getStoredToken as jest.Mock).mockReturnValue('tok');
    (auth.isTokenExpired as jest.Mock).mockReturnValue(false);
    mockApiFetch.mockResolvedValue([member]);
  });

  it('Given a mentorship admin, when the page renders, then Reset Password is not rendered', async () => {
    renderAs(['MENTORSHIP_ADMIN']);
    await screen.findByText(/Jane Doe/);

    expect(screen.queryByRole('button', { name: 'Reset Password' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Create New Member' })).toBeInTheDocument();
  });

  it('Given a leader, when the page renders, then Reset Password is rendered', async () => {
    renderAs(['LEADER']);
    await screen.findByText(/Jane Doe/);

    expect(screen.getByRole('button', { name: 'Reset Password' })).toBeInTheDocument();
  });

  it('Given a user without member write access, when the page renders, then Create New Member is not rendered', async () => {
    renderAs(['MENTOR']);
    await screen.findByText(/Jane Doe/);

    expect(screen.queryByRole('button', { name: 'Create New Member' })).not.toBeInTheDocument();
  });
});
