import '@testing-library/jest-dom';
import { render, screen } from '@testing-library/react';
import mockRouter from 'next-router-mock';
import UsersPage from '@/pages/admin/users';
import * as api from '@/lib/api';
import * as auth from '@/lib/auth';

jest.mock('next/router', () => jest.requireActual('next-router-mock'));
jest.mock('@/components/AdminLayout', () => ({
  __esModule: true,
  default: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));
jest.mock('@/lib/api', () => ({
  ...jest.requireActual('@/lib/api'),
  apiFetch: jest.fn(),
}));
jest.mock('@/lib/auth');

const mockApiFetch = api.apiFetch as jest.Mock;
const mockGetStoredToken = auth.getStoredToken as jest.Mock;
const mockIsTokenExpired = auth.isTokenExpired as jest.Mock;

const user = { id: 'u-1', email: 'jane@wcc.com', roles: ['USER'] };

describe('UsersPage', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockRouter.setCurrentUrl('/admin/users');
    mockGetStoredToken.mockReturnValue('mock-token');
    mockIsTokenExpired.mockReturnValue(false);
    mockApiFetch.mockImplementation((path: string) =>
      Promise.resolve(path === '/api/auth/users' ? [user] : undefined)
    );
  });

  it('Given a listed user, when the page renders, then it shows no Create or Delete controls', async () => {
    render(<UsersPage />);
    await screen.findByText('jane@wcc.com');

    expect(screen.queryByRole('button', { name: 'Delete' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Create' })).toBeNull();
  });
});
