import '@testing-library/jest-dom';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import MentorsPage from '@/pages/admin/mentors/index';
import * as AuthProvider from '@/components/AuthProvider';
import * as mentorService from '@/services/mentorService';
import * as auth from '@/lib/auth';
import mockRouter from 'next-router-mock';

jest.mock('next/router', () => jest.requireActual('next-router-mock'));
jest.mock('@/components/AuthProvider');
jest.mock('@/services/mentorService');
jest.mock('@/lib/auth');

const mockUseAuth = AuthProvider.useAuth as jest.Mock;

const mockGetMentors = mentorService.getMentors as jest.Mock;
const mockApproveMentor = mentorService.approveMentor as jest.Mock;
const mockRejectMentor = mentorService.rejectMentor as jest.Mock;
const mockGetStoredToken = auth.getStoredToken as jest.Mock;
const mockIsTokenExpired = auth.isTokenExpired as jest.Mock;

const pendingMentor = {
  id: 1,
  fullName: 'Pending Mentor',
  email: 'pending@wcc.com',
  position: 'Engineer',
  profileStatus: 'PENDING',
};

const activeMentor = {
  id: 2,
  fullName: 'Active Mentor',
  email: 'active@wcc.com',
  position: 'Tech Lead',
  profileStatus: 'ACTIVE',
};

const rejectedMentor = {
  id: 3,
  fullName: 'Rejected Mentor',
  email: 'rejected@wcc.com',
  position: 'Designer',
  profileStatus: 'REJECTED',
};

describe('MentorsPage', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockRouter.setCurrentUrl('/admin/mentors');
    mockGetStoredToken.mockReturnValue('mock-token');
    mockIsTokenExpired.mockReturnValue(false);
    mockUseAuth.mockReturnValue({
      token: 'mock-token',
      roles: ['ADMIN'],
      member: { fullName: 'Admin' },
      logout: jest.fn(),
    });
  });

  it('when loaded, then each mentor status is displayed', async () => {
    mockGetMentors.mockResolvedValue([pendingMentor, activeMentor, rejectedMentor]);

    render(<MentorsPage />);

    await waitFor(() => {
      expect(screen.getByText('PENDING')).toBeInTheDocument();
      expect(screen.getByText('ACTIVE')).toBeInTheDocument();
      expect(screen.getByText('REJECTED')).toBeInTheDocument();
    });
  });

  it('when mentor is pending, then Approve and Reject actions are shown', async () => {
    mockGetMentors.mockResolvedValue([pendingMentor]);

    render(<MentorsPage />);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /^approve$/i })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /^reject$/i })).toBeInTheDocument();
    });
  });

  it('when mentor is not pending, then Approve and Reject actions are not shown', async () => {
    mockGetMentors.mockResolvedValue([activeMentor, rejectedMentor]);

    render(<MentorsPage />);

    await waitFor(() => {
      expect(screen.getByText('Active Mentor')).toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: /^approve$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^reject$/i })).not.toBeInTheDocument();
  });

  it('when Approve is confirmed, then approveMentor is called and status updates to ACTIVE', async () => {
    const user = userEvent.setup();
    mockGetMentors.mockResolvedValue([pendingMentor]);
    mockApproveMentor.mockResolvedValue({ ...pendingMentor, profileStatus: 'ACTIVE' });

    render(<MentorsPage />);

    const approveBtn = await screen.findByRole('button', { name: /^approve$/i });
    await user.click(approveBtn);

    const confirmBtn = await screen.findByRole('button', { name: /confirm approve/i });
    await user.click(confirmBtn);

    await waitFor(() => {
      expect(mockApproveMentor).toHaveBeenCalledWith(1, 'mock-token');
      expect(screen.getByText('ACTIVE')).toBeInTheDocument();
      expect(screen.getByText(/approved successfully/i)).toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: /^approve$/i })).not.toBeInTheDocument();
  });

  it('when Reject is confirmed with a reason, then rejectMentor is called and status updates', async () => {
    const user = userEvent.setup();
    mockGetMentors.mockResolvedValue([pendingMentor]);
    mockRejectMentor.mockResolvedValue({ ...pendingMentor, profileStatus: 'REJECTED' });

    render(<MentorsPage />);

    const rejectBtn = await screen.findByRole('button', { name: /^reject$/i });
    await user.click(rejectBtn);

    const reasonField = await screen.findByLabelText(/reason for rejection/i);
    await user.type(reasonField, 'Not a good fit for the programme at this time');

    const confirmBtn = screen.getByRole('button', { name: /confirm reject/i });
    await user.click(confirmBtn);

    await waitFor(() => {
      expect(mockRejectMentor).toHaveBeenCalledWith(
        1,
        'Not a good fit for the programme at this time',
        'mock-token'
      );
      expect(screen.getByText('REJECTED')).toBeInTheDocument();
      expect(screen.getByText(/rejected successfully/i)).toBeInTheDocument();
    });
  });

  it('when approve API fails, then error feedback is displayed', async () => {
    const user = userEvent.setup();
    mockGetMentors.mockResolvedValue([pendingMentor]);
    mockApproveMentor.mockRejectedValue(new Error('Mentor is already active'));

    render(<MentorsPage />);

    const approveBtn = await screen.findByRole('button', { name: /^approve$/i });
    await user.click(approveBtn);

    const confirmBtn = await screen.findByRole('button', { name: /confirm approve/i });
    await user.click(confirmBtn);

    await waitFor(() => {
      expect(screen.getByText('Mentor is already active')).toBeInTheDocument();
    });
  });

  it('when API fails on load, then error message is displayed', async () => {
    mockGetMentors.mockRejectedValue(new Error('Server error'));

    render(<MentorsPage />);

    await waitFor(() => {
      expect(screen.getByText('Server error')).toBeInTheDocument();
    });
  });

  it('Given a leader, when mentors load, then Approve and Reject are hidden and clicking a mentor does not navigate to edit', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({
      token: 'mock-token',
      roles: ['LEADER'],
      member: { fullName: 'Leader' },
      logout: jest.fn(),
    });
    mockGetMentors.mockResolvedValue([pendingMentor]);

    render(<MentorsPage />);

    await waitFor(() => {
      expect(screen.getByText('Pending Mentor')).toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: /^approve$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^reject$/i })).not.toBeInTheDocument();

    await user.click(screen.getByText('Pending Mentor'));
    expect(mockRouter.asPath).toBe('/admin/mentors');
  });
});
