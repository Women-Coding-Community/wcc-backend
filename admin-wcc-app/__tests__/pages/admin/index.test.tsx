import '@testing-library/jest-dom';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import mockRouter from 'next-router-mock';
import AdminDashboard from '@/pages/admin/index';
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
const mockGetActiveMentors = mentorService.getActiveMentors as jest.Mock;
const mockGetPublishedCycles = mentorshipService.getPublishedCycles as jest.Mock;

const CURRENT_YEAR = new Date().getFullYear();
const VALID_FEEDBACK_TEXT =
  'This mentorship experience gave me clear, actionable direction for my engineering career. My mentor shared practical resources, reviewed my goals regularly, and helped me prepare confidently for technical interviews.';

const cycle = {
  cycleId: 5,
  cycleYear: 2025,
  cycleMonth: 'OCTOBER',
  mentorshipType: 'Ad-Hoc',
  status: 'COMPLETED',
};

function setupAuth(roles: string[], member: unknown = { id: 1, fullName: 'Me' }) {
  mockUseAuth.mockReturnValue({ token: 'mock-token', roles, member, logout: jest.fn() });
}

async function selectOption(user: ReturnType<typeof userEvent.setup>, label: RegExp, name: RegExp) {
  await user.click(await screen.findByRole('combobox', { name: label }));
  await user.click(await screen.findByRole('option', { name }));
}

const submitButton = () => screen.getByRole('button', { name: /send feedback/i });

describe('AdminDashboard home page feedback creation', () => {
  beforeEach(() => {
    jest.resetAllMocks();
    mockRouter.setCurrentUrl('/admin');
    mockGetStoredToken.mockReturnValue('mock-token');
    mockGetActiveMentors.mockResolvedValue([
      { id: 1, fullName: 'Me' },
      { id: 3, fullName: 'Mentor Ana' },
    ]);
    mockGetPublishedCycles.mockResolvedValue([cycle]);
    mockCreateFeedback.mockResolvedValue({ id: 10 });
  });

  it.each(['ADMIN', 'MENTOR', 'MENTEE', 'VIEWER'])(
    'Given user is %s, when sending community feedback from home page, then it is created',
    async (role) => {
      const user = userEvent.setup();
      setupAuth([role]);
      render(<AdminDashboard />);

      expect(screen.getByRole('link', { name: /view feedback/i })).toHaveAttribute(
        'href',
        '/admin/feedback'
      );

      await selectOption(user, /what is your feedback about/i, /^community$/i);
      fireEvent.change(screen.getByRole('textbox', { name: /your feedback/i }), {
        target: { value: VALID_FEEDBACK_TEXT },
      });
      await user.click(submitButton());

      expect(await screen.findByText(/your feedback was sent/i)).toBeInTheDocument();
      expect(mockCreateFeedback).toHaveBeenCalledWith(
        {
          reviewerId: 1,
          revieweeId: undefined,
          mentorshipCycleId: undefined,
          feedbackType: 'COMMUNITY_GENERAL',
          rating: undefined,
          feedbackText: VALID_FEEDBACK_TEXT,
          year: CURRENT_YEAR,
          isAnonymous: false,
        },
        'mock-token'
      );
    }
  );

  it('Given a mentor review on home page, when all fields are filled, then mentor, cycle and rating are sent', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTEE']);
    mockGetPublishedCycles.mockResolvedValue([{ ...cycle, description: 'Autumn cohort' }]);
    render(<AdminDashboard />);

    await selectOption(user, /what is your feedback about/i, /mentor review/i);
    await selectOption(user, /^mentor$/i, /mentor ana/i);
    await selectOption(user, /mentorship cycle/i, /october 2025 · ad-hoc/i);
    fireEvent.click(screen.getByRole('radio', { name: '4 Stars' }));
    fireEvent.change(screen.getByRole('textbox', { name: /your feedback/i }), {
      target: { value: VALID_FEEDBACK_TEXT },
    });
    await user.click(screen.getByRole('checkbox', { name: /anonymously/i }));
    await user.click(submitButton());

    await waitFor(() =>
      expect(mockCreateFeedback).toHaveBeenCalledWith(
        expect.objectContaining({
          revieweeId: 3,
          mentorshipCycleId: 5,
          feedbackType: 'MENTOR_REVIEW',
          rating: 4,
          feedbackText: VALID_FEEDBACK_TEXT,
          year: 2025,
          isAnonymous: true,
        }),
        'mock-token'
      )
    );
  });

  it('Given a cycle with a description, when choosing a cycle, then the description is shown under its name', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTEE']);
    mockGetPublishedCycles.mockResolvedValue([{ ...cycle, description: 'Autumn cohort' }]);
    render(<AdminDashboard />);

    await selectOption(user, /what is your feedback about/i, /mentor review/i);
    await user.click(screen.getByRole('combobox', { name: /mentorship cycle/i }));

    const option = await screen.findByRole('option');
    expect(within(option).getByText('October 2025 · Ad-Hoc')).toBeInTheDocument();
    expect(within(option).getByText('Autumn cohort')).toBeInTheDocument();

    await user.click(option);

    expect(screen.getByRole('combobox', { name: /mentorship cycle/i })).toHaveTextContent(
      /^October 2025 · Ad-Hoc$/
    );
  });

  it.each([undefined, '   '])(
    'Given a cycle with description "%s", when choosing a cycle, then only its name is shown',
    async (description) => {
      const user = userEvent.setup();
      setupAuth(['MENTEE']);
      mockGetPublishedCycles.mockResolvedValue([{ ...cycle, description }]);
      render(<AdminDashboard />);

      await selectOption(user, /what is your feedback about/i, /mentor review/i);
      await user.click(screen.getByRole('combobox', { name: /mentorship cycle/i }));

      expect(await screen.findByRole('option')).toHaveTextContent(/^October 2025 · Ad-Hoc$/);
    }
  );

  it('Given feedback shorter than 200 characters, when submitting, then validation error is shown and nothing is sent', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTEE']);
    render(<AdminDashboard />);

    await selectOption(user, /what is your feedback about/i, /^community$/i);
    await user.type(screen.getByRole('textbox', { name: /your feedback/i }), 'Too short');
    await user.click(submitButton());

    expect(screen.getByText('Write at least 200 characters (9/200)')).toBeInTheDocument();
    expect(mockCreateFeedback).not.toHaveBeenCalled();
  });

  it('Given the user is a mentor, when choosing a mentor to review, then they are excluded', async () => {
    const user = userEvent.setup();
    setupAuth(['MENTOR']);
    render(<AdminDashboard />);

    await selectOption(user, /what is your feedback about/i, /mentor review/i);
    await user.click(screen.getByRole('combobox', { name: /^mentor$/i }));

    expect(screen.getByRole('option', { name: 'Mentor Ana' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'Me' })).not.toBeInTheDocument();
  });

  it('Given an account without a member profile, when loaded, then the form is replaced by a notice', async () => {
    setupAuth(['ADMIN'], null);
    render(<AdminDashboard />);

    expect(await screen.findByText(/not linked to a member profile/i)).toBeInTheDocument();
  });
});
