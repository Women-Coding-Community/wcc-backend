import { approveMentor, rejectMentor } from '@/services/mentorService';
import { apiFetch } from '@/lib/api';

jest.mock('@/lib/api', () => ({
  apiFetch: jest.fn(),
  getErrorMessage: (error: unknown, fallback = 'Something went wrong') =>
    error instanceof Error && error.message ? error.message : fallback,
}));

describe('mentorService', () => {
  const token = 'fake-token';

  afterEach(() => {
    jest.clearAllMocks();
  });

  it('approveMentor sends a PATCH request to the accept endpoint', async () => {
    const mockResponse = { id: 1, profileStatus: 'ACTIVE' };
    (apiFetch as jest.Mock).mockResolvedValue(mockResponse);

    const result = await approveMentor(1, token);

    expect(apiFetch).toHaveBeenCalledWith('/api/platform/v1/mentors/1/accept', {
      method: 'PATCH',
      token,
    });
    expect(result).toEqual(mockResponse);
  });

  it('rejectMentor sends a PATCH request with the reason to the reject endpoint', async () => {
    const mockResponse = { id: 1, profileStatus: 'REJECTED' };
    (apiFetch as jest.Mock).mockResolvedValue(mockResponse);

    const result = await rejectMentor(1, 'Not a good fit', token);

    expect(apiFetch).toHaveBeenCalledWith('/api/platform/v1/mentors/1/reject', {
      method: 'PATCH',
      body: { reason: 'Not a good fit' },
      token,
    });
    expect(result).toEqual(mockResponse);
  });
});
