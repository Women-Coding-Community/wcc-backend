import '@testing-library/jest-dom';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import mockRouter from 'next-router-mock';
import FeedbackPage from '@/pages/admin/feedback';
import * as AuthProvider from '@/components/AuthProvider';
import * as auth from '@/lib/auth';
import * as feedbackService from '@/services/feedbackService';
import * as mentorshipService from '@/services/mentorshipService';

jest.mock('next/router', () => jest.requireActual('next-router-mock'));
jest.mock('@/components/AuthProvider');
jest.mock('@/lib/auth');
jest.mock('@/services/feedbackService');
jest.mock('@/services/mentorshipService');

const mockUseAuth = AuthProvider.useAuth as jest.Mock;
const mockGetStoredToken = auth.getStoredToken as jest.Mock;
const mockGetFeedback = feedbackService.getFeedback as jest.Mock;
const mockGetSentFeedback = feedbackService.getSentFeedback as jest.Mock;
const mockGetReceivedFeedback = feedbackService.getReceivedFeedback as jest.Mock;
const mockApproveFeedback = feedbackService.approveFeedback as jest.Mock;
const mockUnpublishFeedback = feedbackService.unpublishFeedback as jest.Mock;
const mockDeleteFeedback = feedbackService.deleteFeedback as jest.Mock;
const mockGetPublishedCycles = mentorshipService.getPublishedCycles as jest.Mock;

const cycle = {
  cycleId: 5,
  cycleYear: 2026,
  cycleMonth: 'OCTOBER',
  mentorshipType: 'Ad-Hoc',
  status: 'COMPLETED',
};

const pendingMentorFeedback = {
  id: 9,
  reviewerId: null,
  reviewerName: null,
  revieweeName: 'Mentor Ana',
  mentorshipCycleId: 5,
  feedbackType: 'MENTOR_REVIEW',
  rating: 5,
  feedbackText: 'Ana was very helpful',
  isAnonymous: true,
  isApproved: false,
  status: 'PENDING',
};

const pendingCommunityFeedback = {
  id: 12,
  reviewerId: 7,
  reviewerName: 'QA Member',
  feedbackType: 'COMMUNITY_GENERAL',
  rating: 5,
  feedbackText: 'Great community events',
  isAnonymous: false,
  isApproved: false,
  status: 'PENDING',
};

function setupAuth(roles: string[], member: unknown = { id: 1, fullName: 'Me' }) {
  mockUseAuth.mockReturnValue({ token: 'mock-token', roles, member, logout: jest.fn() });
}

describe('FeedbackPage', () => {
  beforeEach(() => {
    jest.resetAllMocks();
    mockRouter.setCurrentUrl('/admin/feedback');
    mockGetStoredToken.mockReturnValue('mock-token');
    mockGetPublishedCycles.mockResolvedValue([cycle]);
    mockGetSentFeedback.mockResolvedValue([]);
    mockGetReceivedFeedback.mockResolvedValue([]);
    mockGetFeedback.mockResolvedValue([]);
  });

  it('Given a member, when loaded, then shows read-only sent feedback with Pending, Approved, and Not Published statuses', async () => {
    setupAuth(['MENTEE']);
    mockGetSentFeedback.mockResolvedValue([
      { ...pendingMentorFeedback, id: 1, status: 'PENDING', feedbackText: 'Waiting review' },
      {
        ...pendingMentorFeedback,
        id: 2,
        isApproved: true,
        status: 'APPROVED',
        feedbackText: 'Published review',
      },
      {
        ...pendingCommunityFeedback,
        id: 3,
        isApproved: false,
        status: 'NOT_PUBLISHED',
        feedbackText: 'Kept private review',
      },
    ]);

    render(<FeedbackPage />);

    expect(await screen.findByText('Feedback you sent')).toBeInTheDocument();
    expect(screen.getByText('Waiting review')).toBeInTheDocument();
    expect(screen.getByText('Published review')).toBeInTheDocument();
    expect(screen.getByText('Kept private review')).toBeInTheDocument();
    expect(screen.getByText('Pending')).toBeInTheDocument();
    expect(screen.getByText('Approved')).toBeInTheDocument();
    expect(screen.getByText('Not Published')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /edit|update/i })).not.toBeInTheDocument();
    expect(screen.queryByText('Feedback received as a mentor')).not.toBeInTheDocument();
    expect(screen.queryByText('Mentorship feedback')).not.toBeInTheDocument();
    expect(screen.queryByText('Website & community feedback')).not.toBeInTheDocument();
    expect(mockGetFeedback).not.toHaveBeenCalled();
  });

  it('Given a mentor, when loaded, then shows both sent feedback and received mentor feedback sections', async () => {
    setupAuth(['MENTOR']);
    mockGetSentFeedback.mockResolvedValue([
      { ...pendingCommunityFeedback, id: 20, status: 'APPROVED', isApproved: true },
    ]);
    mockGetReceivedFeedback.mockResolvedValue([
      {
        id: 30,
        reviewerId: null,
        reviewerName: null,
        revieweeId: 1,
        mentorshipCycleId: 5,
        feedbackType: 'MENTOR_REVIEW',
        rating: 5,
        feedbackText: 'Inspiring mentor guidance!',
        isAnonymous: true,
        isApproved: true,
        status: 'APPROVED',
      },
    ]);

    render(<FeedbackPage />);

    expect(await screen.findByText('Feedback you sent')).toBeInTheDocument();
    expect(await screen.findByText('Feedback received as a mentor')).toBeInTheDocument();
    expect(await screen.findByText('Inspiring mentor guidance!')).toBeInTheDocument();
    expect(screen.getByText('By Anonymous')).toBeInTheDocument();
    expect(screen.getByText('5.0 / 5')).toBeInTheDocument();
    expect(screen.queryByText('Mentorship feedback')).not.toBeInTheDocument();
    expect(screen.queryByText('Website & community feedback')).not.toBeInTheDocument();
  });

  it('Given MENTORSHIP_ADMIN, when loaded, then sees only Mentorship feedback moderation with 3 tabs and can mark Not Published', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTORSHIP_ADMIN']);
    mockGetFeedback.mockResolvedValue([pendingMentorFeedback]);

    render(<FeedbackPage />);

    expect(await screen.findByText('Mentorship feedback')).toBeInTheDocument();
    expect(screen.queryByText('Website & community feedback')).not.toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Review feedback' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Approved' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Not Published' })).toBeInTheDocument();

    expect(await screen.findByText('Ana was very helpful')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /^not published$/i }));

    await waitFor(() => expect(mockUnpublishFeedback).toHaveBeenCalledWith(9, 'mock-token'));
    expect(await screen.findByText(/no feedback waiting for review/i)).toBeInTheDocument();

    await user.click(screen.getByRole('tab', { name: 'Not Published' }));
    await waitFor(() =>
      expect(mockGetFeedback).toHaveBeenLastCalledWith(
        { status: 'NOT_PUBLISHED', feedbackType: undefined },
        'mock-token'
      )
    );
  });

  it('Given LEADER, when loaded, then sees only Website & community feedback moderation', async () => {
    const user = userEvent.setup();
    setupAuth(['LEADER']);
    mockGetFeedback.mockResolvedValue([pendingCommunityFeedback]);

    render(<FeedbackPage />);

    expect(await screen.findByText('Website & community feedback')).toBeInTheDocument();
    expect(screen.queryByText('Mentorship feedback')).not.toBeInTheDocument();
    expect(await screen.findByText('Great community events')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /^approve$/i }));
    await waitFor(() => expect(mockApproveFeedback).toHaveBeenCalledWith(12, 'mock-token'));
  });

  it('Given ADMIN, when loaded, then sees both separated moderation sections and confirms delete', async () => {
    const user = userEvent.setup();
    setupAuth(['ADMIN']);
    mockGetFeedback.mockImplementation(({ feedbackType }) => {
      if (feedbackType === 'COMMUNITY_GENERAL') return Promise.resolve([pendingCommunityFeedback]);
      return Promise.resolve([pendingMentorFeedback]);
    });

    render(<FeedbackPage />);

    expect(await screen.findByText('Mentorship feedback')).toBeInTheDocument();
    expect(await screen.findByText('Website & community feedback')).toBeInTheDocument();

    const deleteButtons = await screen.findAllByRole('button', { name: /^delete$/i });
    await user.click(deleteButtons[0]);
    expect(mockDeleteFeedback).not.toHaveBeenCalled();

    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: /confirm delete/i }));
    await waitFor(() => expect(mockDeleteFeedback).toHaveBeenCalledWith(9, 'mock-token'));
  });

  it('Given no stored token, when loaded, then redirects to /login', async () => {
    mockGetStoredToken.mockReturnValue(null);
    mockUseAuth.mockReturnValue({ token: null, roles: [], member: null, logout: jest.fn() });
    render(<FeedbackPage />);

    await waitFor(() => expect(mockRouter.pathname).toBe('/login'));
  });
});
