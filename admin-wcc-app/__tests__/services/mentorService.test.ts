import { apiFetch } from '@/lib/api';
import {
  approveMentor,
  formatDriveImageUrl,
  rejectMentor,
} from '@/services/mentorService';

jest.mock('@/lib/api', () => ({
  apiFetch: jest.fn(),
  getErrorMessage: (error: unknown, fallback = 'Something went wrong') =>
    error instanceof Error && error.message ? error.message : fallback,
}));

describe('formatDriveImageUrl', () => {
  it('Given a Drive file URL, when formatting it, then use the thumbnail endpoint', () => {
    expect(formatDriveImageUrl('https://drive.google.com/file/d/file_123/view')).toBe(
      'https://drive.google.com/thumbnail?id=file_123&sz=w400'
    );
  });

  it('Given an external URL with an id query parameter, when formatting it, then preserve it', () => {
    const externalUrl = 'https://example.com/avatar?id=123';

    expect(formatDriveImageUrl(externalUrl)).toBe(externalUrl);
  });
});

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
