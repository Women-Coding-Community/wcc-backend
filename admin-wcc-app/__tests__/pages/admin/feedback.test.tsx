import '@testing-library/jest-dom';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import mockRouter from 'next-router-mock';
import FeedbackPage from '@/pages/admin/feedback';
import * as AuthProvider from '@/components/AuthProvider';
import * as auth from '@/lib/auth';
import * as feedbackService from '@/services/feedbackService';
import * as mentorService from '@/services/mentorService';
import * as mentorshipService from '@/services/mentorshipService';

jest.mock('next/router', () => jest.requireActual('next-router-mock'));
jest.mock('@/components/AuthProvider');
jest.mock('@/lib/auth');
jest.mock('@/services/feedbackService');
jest.mock('@/services/mentorService');
jest.mock('@/services/mentorshipService');

const mockUseAuth = AuthProvider.useAuth as jest.Mock;
const mockGetStoredToken = auth.getStoredToken as jest.Mock;
const mockCreateFeedback = feedbackService.createFeedback as jest.Mock;
const mockGetFeedback = feedbackService.getFeedback as jest.Mock;
const mockApproveFeedback = feedbackService.approveFeedback as jest.Mock;
const mockDeleteFeedback = feedbackService.deleteFeedback as jest.Mock;
const mockGetActiveMentors = mentorService.getActiveMentors as jest.Mock;
const mockGetPublishedCycles = mentorshipService.getPublishedCycles as jest.Mock;

const CURRENT_YEAR = new Date().getFullYear();

const cycle = {
  cycleId: 5,
  cycleYear: 2026,
  cycleMonth: 'OCTOBER',
  mentorshipType: 'Ad-Hoc',
  status: 'COMPLETED',
};

const pendingFeedback = {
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
};

function setupAuth(roles: string[], member: unknown = { id: 1, fullName: 'Me' }) {
  mockUseAuth.mockReturnValue({ token: 'mock-token', roles, member, logout: jest.fn() });
}

async function selectOption(user: ReturnType<typeof userEvent.setup>, label: RegExp, name: RegExp) {
  await user.click(await screen.findByRole('combobox', { name: label }));
  await user.click(await screen.findByRole('option', { name }));
}

const submitButton = () => screen.getByRole('button', { name: /send feedback/i });

describe('FeedbackPage', () => {
  beforeEach(() => {
    jest.resetAllMocks();
    mockRouter.setCurrentUrl('/admin/feedback');
    mockGetStoredToken.mockReturnValue('mock-token');
    mockGetActiveMentors.mockResolvedValue([
      { id: 1, fullName: 'Me' },
      { id: 3, fullName: 'Mentor Ana' },
    ]);
    mockGetPublishedCycles.mockResolvedValue([cycle]);
    mockGetFeedback.mockResolvedValue([]);
    mockCreateFeedback.mockResolvedValue({ id: 10 });
  });

  it.each(['ADMIN', 'MENTOR', 'MENTEE', 'VIEWER'])(
    'Given user is %s, when sending community feedback, then it is created for that member',
    async (role) => {
      const user = userEvent.setup();
      setupAuth([role]);
      render(<FeedbackPage />);

      await selectOption(user, /what is your feedback about/i, /^community$/i);
      await user.type(screen.getByRole('textbox', { name: /your feedback/i }), 'Great community');
      await user.click(submitButton());

      expect(await screen.findByText(/your feedback was sent/i)).toBeInTheDocument();
      expect(mockCreateFeedback).toHaveBeenCalledWith(
        {
          reviewerId: 1,
          revieweeId: undefined,
          mentorshipCycleId: undefined,
          feedbackType: 'COMMUNITY_GENERAL',
          rating: undefined,
          feedbackText: 'Great community',
          year: CURRENT_YEAR,
          isAnonymous: false,
        },
        'mock-token'
      );
    }
  );

  it('Given a mentor review, when all fields are filled, then mentor, cycle and rating are sent', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTEE']);
    render(<FeedbackPage />);

    await selectOption(user, /what is your feedback about/i, /mentor review/i);
    await selectOption(user, /^mentor$/i, /mentor ana/i);
    await selectOption(user, /mentorship cycle/i, /october 2026 · ad-hoc/i);
    // MUI Rating derives the hovered star from its width, which is 0 in jsdom, so skip mouse moves
    fireEvent.click(screen.getByRole('radio', { name: '4 Stars' }));
    await user.type(screen.getByRole('textbox', { name: /your feedback/i }), 'Very helpful');
    await user.click(screen.getByRole('checkbox', { name: /anonymously/i }));
    await user.click(submitButton());

    await waitFor(() =>
      expect(mockCreateFeedback).toHaveBeenCalledWith(
        expect.objectContaining({
          revieweeId: 3,
          mentorshipCycleId: 5,
          feedbackType: 'MENTOR_REVIEW',
          rating: 4,
          isAnonymous: true,
        }),
        'mock-token'
      )
    );
  });

  it('Given a mentor review, when required fields are empty, then errors are shown and nothing is sent', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTEE']);
    render(<FeedbackPage />);

    await selectOption(user, /what is your feedback about/i, /mentor review/i);
    await user.click(submitButton());

    expect(screen.getByText('Select a mentor')).toBeInTheDocument();
    expect(screen.getByText('Select a mentorship cycle')).toBeInTheDocument();
    expect(screen.getByText('Select a rating')).toBeInTheDocument();
    expect(screen.getByText('Write your feedback')).toBeInTheDocument();
    expect(mockCreateFeedback).not.toHaveBeenCalled();

    await selectOption(user, /^mentor$/i, /mentor ana/i);
    expect(screen.queryByText('Select a mentor')).not.toBeInTheDocument();
    expect(screen.getByText('Select a rating')).toBeInTheDocument();
  });

  it('Given the user is a mentor, when choosing a mentor to review, then they are not listed', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTOR']);
    render(<FeedbackPage />);

    await selectOption(user, /what is your feedback about/i, /mentor review/i);
    await user.click(screen.getByRole('combobox', { name: /^mentor$/i }));

    expect(screen.getByRole('option', { name: 'Mentor Ana' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'Me' })).not.toBeInTheDocument();
  });

  it('Given the API rejects the feedback, when sending, then the error is shown and the text is kept', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTEE']);
    mockCreateFeedback.mockRejectedValue(new Error('feedbackText: too short'));
    render(<FeedbackPage />);

    await selectOption(user, /what is your feedback about/i, /^community$/i);
    const text = screen.getByRole('textbox', { name: /your feedback/i });
    await user.type(text, 'Hi');
    await user.click(submitButton());

    expect(await screen.findByText('feedbackText: too short')).toBeInTheDocument();
    expect(text).toHaveValue('Hi');
  });

  it.each(['LEADER', 'MENTOR', 'MENTEE', 'VIEWER'])(
    'Given user is %s, when loaded, then the review section is hidden',
    async (role) => {
      setupAuth([role]);
      render(<FeedbackPage />);

      await screen.findByRole('button', { name: /send feedback/i });
      expect(screen.queryByText('Review feedback')).not.toBeInTheDocument();
      expect(mockGetFeedback).not.toHaveBeenCalled();
    }
  );

  it.each(['ADMIN', 'MENTORSHIP_ADMIN'])(
    'Given user is %s, when approving pending feedback, then it leaves the pending list',
    async (role) => {
      const user = userEvent.setup();
      setupAuth([role]);
      mockGetFeedback.mockResolvedValue([pendingFeedback]);
      render(<FeedbackPage />);

      expect(await screen.findByText('Ana was very helpful')).toBeInTheDocument();
      expect(
        await screen.findByText('Mentor review · Mentor Ana · October 2026')
      ).toBeInTheDocument();
      expect(screen.getByText('Anonymous')).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: /approve/i }));

      expect(await screen.findByText(/no feedback waiting for review/i)).toBeInTheDocument();
      expect(mockApproveFeedback).toHaveBeenCalledWith(9, 'mock-token');
    }
  );

  it('Given user is ADMIN, when deleting feedback, then it is deleted only after confirmation', async () => {
    const user = userEvent.setup();
    setupAuth(['ADMIN']);
    mockGetFeedback.mockResolvedValue([pendingFeedback]);
    render(<FeedbackPage />);

    await user.click(await screen.findByRole('button', { name: /^delete$/i }));
    expect(mockDeleteFeedback).not.toHaveBeenCalled();
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: /confirm delete/i }));

    await waitFor(() => expect(mockDeleteFeedback).toHaveBeenCalledWith(9, 'mock-token'));
    expect(await screen.findByText(/no feedback waiting for review/i)).toBeInTheDocument();
  });

  it('Given user is ADMIN, when filtering by approved, then approved feedback is requested', async () => {
    const user = userEvent.setup();
    setupAuth(['ADMIN']);
    render(<FeedbackPage />);

    await selectOption(user, /^status$/i, /^approved$/i);

    await waitFor(() =>
      expect(mockGetFeedback).toHaveBeenLastCalledWith(
        { isApproved: true, feedbackType: undefined },
        'mock-token'
      )
    );
  });

  it('Given an account without a member profile, when loaded, then the form is replaced by a notice', async () => {
    setupAuth(['ADMIN'], null);
    render(<FeedbackPage />);

    expect(await screen.findByText(/not linked to a member profile/i)).toBeInTheDocument();
  });

  it('Given no stored token, when loaded, then redirects to /login', async () => {
    mockGetStoredToken.mockReturnValue(null);
    mockUseAuth.mockReturnValue({ token: null, roles: [], member: null, logout: jest.fn() });
    render(<FeedbackPage />);

    await waitFor(() => expect(mockRouter.pathname).toBe('/login'));
  });
});
