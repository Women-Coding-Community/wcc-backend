import '@testing-library/jest-dom';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import EditMentorForm from '@/components/EditMentor/EditMentorForm';
import * as mentorService from '@/services/mentorService';
import * as api from '@/lib/api';
import * as auth from '@/lib/auth';

// eslint-disable-next-line @typescript-eslint/no-require-imports
jest.mock('next/router', () => require('next-router-mock'));
jest.mock('@/services/mentorService');
jest.mock('@/lib/api');
jest.mock('@/lib/auth');

global.scrollTo = jest.fn();

const mockGetMentorById = mentorService.getMentorById as jest.Mock;
const mockGetMentorProfilePicture = mentorService.getMentorProfilePicture as jest.Mock;
const mockUploadMentorProfilePicture =
  mentorService.uploadMentorProfilePicture as jest.MockedFunction<
    typeof mentorService.uploadMentorProfilePicture
  >;
const mockApiFetch = api.apiFetch as jest.MockedFunction<typeof api.apiFetch>;
const mockGetStoredToken = auth.getStoredToken as jest.Mock;

const fakeMentor = {
  id: 7,
  fullName: 'Jane Smith',
  email: 'jane@example.com',
  position: 'Senior Engineer',
  slackDisplayName: 'janesmith',
  companyName: 'Acme',
  city: 'Berlin',
  country: { countryCode: 'DE', countryName: 'Germany' },
  profileStatus: 'ACTIVE',
  bio: 'Experienced engineer',
  calendlyLink: 'https://calendly.com/jane',
  spokenLanguages: ['English', 'German'],
  skills: {
    yearsExperience: 8,
    areas: [{ technicalArea: 'BACKEND', proficiencyLevel: 'EXPERT' }],
    languages: [{ language: 'JAVA', proficiencyLevel: 'EXPERT' }],
    mentorshipFocus: ['GROW_MID_TO_SENIOR'],
  },
  menteeSection: {
    idealMentee: 'Motivated learner',
    additional: 'Extra info',
    longTerm: null,
    adHoc: [{ month: 'JANUARY', hours: 2 }],
  },
  resources: {
    books: ['Clean Code', 'Refactoring'],
    links: [],
  },
  network: [],
};

describe('EditMentorForm', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockGetStoredToken.mockReturnValue('mock-token');
    mockGetMentorProfilePicture.mockResolvedValue(null);
    mockUploadMentorProfilePicture.mockResolvedValue('https://drive.google.com/thumbnail?id=photo');
    mockApiFetch.mockResolvedValue(null);
  });

  it('Given a valid mentorId, when form loads, then mentor data is fetched and pre-fills the form', async () => {
    mockGetMentorById.mockResolvedValue(fakeMentor);

    render(<EditMentorForm mentorId="7" />);

    await waitFor(() => {
      expect(screen.getByDisplayValue('Jane Smith')).toBeInTheDocument();
      expect(screen.getByDisplayValue('jane@example.com')).toBeInTheDocument();
      expect(screen.getByDisplayValue('Senior Engineer')).toBeInTheDocument();
      expect(screen.getByDisplayValue('janesmith')).toBeInTheDocument();
      expect(screen.getByDisplayValue('https://calendly.com/jane')).toBeInTheDocument();
    });
  });

  //   it.skip('Given a valid mentorId, when form loads, then books array is joined as newline-separated text', async () => {
  //     mockGetMentorById.mockResolvedValue(fakeMentor);
  //
  //     render(<EditMentorForm mentorId="7" />);
  //
  //     await waitFor(() => {
  //       const booksField = screen.getByLabelText(/recommend books/i);
  //       expect(booksField).toHaveValue('Clean Code\nRefactoring');
  //     });
  //   });

  it('Given a valid mentorId, when form loads, then profile picture section is shown', async () => {
    mockGetMentorById.mockResolvedValue(fakeMentor);

    render(<EditMentorForm mentorId="7" />);

    await waitFor(() => {
      expect(screen.getByText('Profile Picture')).toBeInTheDocument();
    });
  });

  it('Given mentor fetch returns null, when form loads, then error message is shown', async () => {
    mockGetMentorById.mockResolvedValue(null);

    render(<EditMentorForm mentorId="99" />);

    await waitFor(() => {
      expect(screen.getByText(/mentor with id 99 not found/i)).toBeInTheDocument();
    });
  });

  it('Given mentor fetch fails, when form loads, then error message is shown', async () => {
    mockGetMentorById.mockRejectedValue(new Error('Network error'));

    render(<EditMentorForm mentorId="7" />);

    await waitFor(() => {
      expect(screen.getByText('Network error')).toBeInTheDocument();
    });
  });

  it('Given form is loaded, when Save Profile is clicked, then PUT request is made with mentor data', async () => {
    const user = userEvent.setup();
    mockGetMentorById.mockResolvedValue(fakeMentor);
    mockApiFetch.mockResolvedValueOnce({});

    render(<EditMentorForm mentorId="7" />);

    await screen.findByDisplayValue('Jane Smith');

    const schedulingLink = screen.getByRole('textbox', { name: /scheduling link/i });
    await user.clear(schedulingLink);
    await user.type(schedulingLink, 'https://calendar.google.com/jane');

    const saveBtn = screen.getAllByRole('button', { name: /save profile/i })[0];
    await user.click(saveBtn);

    await waitFor(() => {
      expect(mockApiFetch).toHaveBeenCalledWith(
        '/api/platform/v1/mentors/7',
        expect.objectContaining({
          method: 'PUT',
          body: expect.objectContaining({ calendlyLink: 'https://calendar.google.com/jane' }),
        })
      );
    });
  });

  it('Given a legacy link has only a label, when form loads and Save Profile is clicked, then the label is kept as the link title in the PUT body', async () => {
    const user = userEvent.setup();
    mockGetMentorById.mockResolvedValue({
      ...fakeMentor,
      resources: {
        books: [],
        links: [{ label: 'Legacy docs', uri: 'https://legacy.example.com' }],
      },
    });
    mockApiFetch.mockResolvedValueOnce({});

    render(<EditMentorForm mentorId="7" />);

    await screen.findByDisplayValue('Jane Smith');
    expect(screen.getByDisplayValue('Legacy docs')).toBeInTheDocument();

    const saveBtn = screen.getAllByRole('button', { name: /save profile/i })[0];
    await user.click(saveBtn);

    await waitFor(() => {
      expect(mockApiFetch).toHaveBeenCalledWith(
        '/api/platform/v1/mentors/7',
        expect.objectContaining({
          method: 'PUT',
          body: expect.objectContaining({
            resources: expect.objectContaining({
              links: [{ title: 'Legacy docs', uri: 'https://legacy.example.com' }],
            }),
          }),
        })
      );
    });
  });

  it('Given form is loaded, when Save Profile succeeds, then success message is shown', async () => {
    const user = userEvent.setup();
    mockGetMentorById.mockResolvedValue(fakeMentor);
    mockApiFetch.mockResolvedValueOnce({});

    render(<EditMentorForm mentorId="7" />);

    await screen.findByDisplayValue('Jane Smith');

    const saveBtn = screen.getAllByRole('button', { name: /save profile/i })[0];
    await user.click(saveBtn);

    await waitFor(() => {
      expect(screen.getByText('Profile updated successfully!')).toBeInTheDocument();
    });
  });

  it('Given a picture upload is in progress, when submitting the form, then do not save concurrently', async () => {
    mockGetMentorById.mockResolvedValue(fakeMentor);
    mockUploadMentorProfilePicture.mockReturnValue(new Promise<string>(() => {}));
    URL.createObjectURL = jest.fn(() => 'blob:profile-picture');
    URL.revokeObjectURL = jest.fn();

    const { container } = render(<EditMentorForm mentorId="7" />);
    await screen.findByDisplayValue('Jane Smith');

    const fileInput = container.querySelector<HTMLInputElement>('input[type="file"]');
    expect(fileInput).not.toBeNull();
    fireEvent.change(fileInput!, {
      target: { files: [new File(['photo'], 'photo.png', { type: 'image/png' })] },
    });

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /uploading/i })).toBeDisabled();
    });
    expect(screen.getAllByRole('button', { name: /save profile/i })).toHaveLength(2);
    expect(
      screen
        .getAllByRole('button', { name: /save profile/i })
        .every((button) => button.hasAttribute('disabled'))
    ).toBe(true);

    await act(async () => {
      fireEvent.submit(container.querySelector('form')!);
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    expect(mockApiFetch).not.toHaveBeenCalled();
  });

  it('Given a profile save is in progress, when selecting a picture, then do not upload concurrently', async () => {
    const user = userEvent.setup();
    mockGetMentorById.mockResolvedValue(fakeMentor);
    mockApiFetch.mockImplementation(() => new Promise(() => {}));

    const { container } = render(<EditMentorForm mentorId="7" />);
    await screen.findByDisplayValue('Jane Smith');
    await user.click(screen.getAllByRole('button', { name: /save profile/i })[0]);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /change picture/i })).toBeDisabled();
    });
    const fileInput = container.querySelector<HTMLInputElement>('input[type="file"]');
    expect(fileInput).not.toBeNull();
    fireEvent.change(fileInput!, {
      target: { files: [new File(['photo'], 'photo.png', { type: 'image/png' })] },
    });

    expect(mockUploadMentorProfilePicture).not.toHaveBeenCalled();
  });

  it('Given form is loaded, when Save Profile fails, then error message is shown', async () => {
    const user = userEvent.setup();
    mockGetMentorById.mockResolvedValue(fakeMentor);
    mockApiFetch.mockRejectedValueOnce(new Error('Save failed'));

    render(<EditMentorForm mentorId="7" />);

    await screen.findByDisplayValue('Jane Smith');

    const saveBtn = screen.getAllByRole('button', { name: /save profile/i })[0];
    await user.click(saveBtn);

    await waitFor(() => {
      expect(screen.getByText('Save failed')).toBeInTheDocument();
    });
  });

  it('Given mentor is missing required data, when Save Profile is clicked, then validation summary is shown and no PUT is made', async () => {
    const user = userEvent.setup();
    mockGetMentorById.mockResolvedValue({ ...fakeMentor, spokenLanguages: [] });

    render(<EditMentorForm mentorId="7" />);

    await screen.findByDisplayValue('Jane Smith');

    const saveBtn = screen.getAllByRole('button', { name: /save profile/i })[0];
    await user.click(saveBtn);

    await waitFor(() => {
      expect(screen.getByText(/Please fix the following before saving/i)).toBeInTheDocument();
    });
    expect(mockApiFetch).not.toHaveBeenCalledWith(
      '/api/platform/v1/mentors/7',
      expect.objectContaining({ method: 'PUT' })
    );
  });

  it('Given no token, when form loads, then getMentorById is not called', async () => {
    mockGetStoredToken.mockReturnValue(null);

    render(<EditMentorForm mentorId="7" />);

    await waitFor(() => {
      expect(mockGetMentorById).not.toHaveBeenCalled();
    });
  });
});
