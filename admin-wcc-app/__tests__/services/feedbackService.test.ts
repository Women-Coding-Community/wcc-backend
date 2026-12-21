import {
  approveFeedback,
  createFeedback,
  deleteFeedback,
  getFeedback,
  getReceivedFeedback,
  getSentFeedback,
  unpublishFeedback,
} from '@/services/feedbackService';
import { getActiveMentors } from '@/services/mentorService';
import { getPublishedCycles } from '@/services/mentorshipService';
import { apiFetch } from '@/lib/api';
import { FeedbackRequest } from '@/types/feedback';

jest.mock('../../lib/api', () => ({ apiFetch: jest.fn() }));

const mockApiFetch = apiFetch as jest.Mock;
const token = 'fake-token';

describe('feedbackService', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockApiFetch.mockResolvedValue(undefined);
  });

  it('should POST new feedback', async () => {
    const request: FeedbackRequest = {
      reviewerId: 1,
      feedbackType: 'COMMUNITY_GENERAL',
      feedbackText: 'Great community',
      year: 2026,
      isAnonymous: false,
    };

    await createFeedback(request, token);

    expect(mockApiFetch).toHaveBeenCalledWith('/api/platform/v1/feedback', {
      method: 'POST',
      body: request,
      token,
    });
  });

  it('should query moderation feedback by status and optional type', async () => {
    await getFeedback({ status: 'PENDING' }, token);
    await getFeedback({ status: 'NOT_PUBLISHED', feedbackType: 'MENTOR_REVIEW' }, token);

    expect(mockApiFetch).toHaveBeenNthCalledWith(1, '/api/platform/v1/feedback?status=PENDING', {
      token,
    });
    expect(mockApiFetch).toHaveBeenNthCalledWith(
      2,
      '/api/platform/v1/feedback?status=NOT_PUBLISHED&feedbackType=MENTOR_REVIEW',
      { token }
    );
  });

  it('should fetch sent and received personal feedback', async () => {
    await getSentFeedback(token);
    await getReceivedFeedback(token);

    expect(mockApiFetch).toHaveBeenNthCalledWith(1, '/api/platform/v1/feedback/sent', { token });
    expect(mockApiFetch).toHaveBeenNthCalledWith(2, '/api/platform/v1/feedback/received', {
      token,
    });
  });

  it('should approve, unpublish, and delete feedback by ID', async () => {
    await approveFeedback(7, token);
    await unpublishFeedback(7, token);
    await deleteFeedback(7, token);

    expect(mockApiFetch).toHaveBeenNthCalledWith(1, '/api/platform/v1/feedback/7/approve', {
      method: 'PATCH',
      token,
    });
    expect(mockApiFetch).toHaveBeenNthCalledWith(2, '/api/platform/v1/feedback/7/unpublish', {
      method: 'PATCH',
      token,
    });
    expect(mockApiFetch).toHaveBeenNthCalledWith(3, '/api/platform/v1/feedback/7', {
      method: 'DELETE',
      token,
    });
  });

  it('should load mentors and cycles from endpoints open to every member', async () => {
    mockApiFetch.mockResolvedValueOnce({ mentors: [{ id: 3, fullName: 'Ana' }] });

    expect(await getActiveMentors(token)).toEqual([{ id: 3, fullName: 'Ana' }]);
    await getPublishedCycles(token);

    expect(mockApiFetch).toHaveBeenNthCalledWith(1, '/api/cms/v1/mentorship/mentors', { token });
    expect(mockApiFetch).toHaveBeenNthCalledWith(2, '/api/platform/v1/mentorship/cycles', {
      token,
    });
  });
});
