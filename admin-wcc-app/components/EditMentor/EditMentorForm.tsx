import { useEffect, useRef, useState } from 'react';
import { Alert, Box, Button, CircularProgress, Paper, Stack, Typography } from '@mui/material';
import SaveIcon from '@mui/icons-material/Save';

import { FieldErrors, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { apiFetch } from '@/lib/api';
import { trackEvent } from '@/lib/analytics';
import { getStoredToken } from '@/lib/auth';
import { EditMentorFormData, editMentorSchema } from './schema';
import ProfilePictureSection from './ProfilePictureSection';
import PersonalInfoSection from './PersonalInfoSection';
import BioSection from './BioSection';
import SkillsSection from './SkillsSection';
import MentorshipAvailabilitySection from './MentorshipAvailabilitySection';
import ResourcesSection from './ResourcesSection';
import {
  getMentorById,
  getMentorProfilePicture,
  uploadMentorProfilePicture,
} from '@/services/mentorService';
import { MentorItem } from '@/types/mentor';

const MONTHS = [
  'JANUARY',
  'FEBRUARY',
  'MARCH',
  'APRIL',
  'MAY',
  'JUNE',
  'JULY',
  'AUGUST',
  'SEPTEMBER',
  'OCTOBER',
  'NOVEMBER',
  'DECEMBER',
];

function deriveMentorshipType(menteeSection?: MentorItem['menteeSection']): string[] {
  const types: string[] = [];
  if (menteeSection?.longTerm) types.push('LONG_TERM');
  if (menteeSection?.adHoc?.length) types.push('AD_HOC');
  return types;
}

function buildDefaultValues(mentor: MentorItem): EditMentorFormData {
  const adHocMap = new Map((mentor.menteeSection?.adHoc ?? []).map((a) => [a.month, a.hours]));

  const booksRaw = mentor.resources?.books;
  const booksString = Array.isArray(booksRaw) ? booksRaw.join('\n') : (booksRaw ?? '');

  return {
    fullName: mentor.fullName ?? '',
    email: mentor.email ?? '',
    position: mentor.position ?? '',
    slackDisplayName: mentor.slackDisplayName ?? '',
    companyName: mentor.companyName ?? '',
    city: mentor.city ?? '',
    country: mentor.country
      ? {
          countryCode: mentor.country.countryCode ?? '',
          countryName: mentor.country.countryName ?? '',
        }
      : null,
    spokenLanguages: mentor.spokenLanguages ?? [],
    bio: mentor.bio ?? '',
    yearsExperience: mentor.skills?.yearsExperience ?? 0,
    technicalAreas: (mentor.skills?.areas ?? []).map((a) => ({
      technicalArea: a.technicalArea,
      proficiencyLevel: a.proficiencyLevel ?? '',
    })),
    programmingLanguages: (mentor.skills?.languages ?? []).map((l) => ({
      language: l.language,
      proficiencyLevel: l.proficiencyLevel ?? '',
    })),
    mentorshipFocus: mentor.skills?.mentorshipFocus ?? [],
    mentorshipType: deriveMentorshipType(mentor.menteeSection),
    longTermNumMentee: mentor.menteeSection?.longTerm?.numMentee ?? 1,
    longTermHours: mentor.menteeSection?.longTerm?.hours ?? 2,
    idealMentee: mentor.menteeSection?.idealMentee ?? '',
    additionalInfo: mentor.menteeSection?.additional ?? '',
    calendlyLink: mentor.calendlyLink ?? '',
    monthAvailability: MONTHS.map((month) => ({
      month,
      hours: adHocMap.get(month) ?? 0,
      enabled: adHocMap.has(month) && (adHocMap.get(month) ?? 0) > 0,
    })),
    books: booksString,
    links: (mentor.resources?.links ?? []).map((link) => ({
      title: (link.title || link.label || '').trim(),
      uri: link.uri,
    })),
    network: mentor.network ?? [],
  };
}

interface EditMentorFormProps {
  mentorId: string;
}

export default function EditMentorForm({ mentorId }: EditMentorFormProps) {
  const [mentor, setMentor] = useState<MentorItem | null>(null);
  const [fetchLoading, setFetchLoading] = useState(true);
  const [fetchError, setFetchError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [apiError, setApiError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [profilePictureUrl, setProfilePictureUrl] = useState<string | undefined>(undefined);
  const [profilePictureUploading, setProfilePictureUploading] = useState(false);
  const [adHocWarning, setAdHocWarning] = useState<string | null>(null);
  const operationInProgress = useRef(false);

  const {
    control,
    handleSubmit,
    reset,
    setValue,
    formState: { errors },
  } = useForm<EditMentorFormData>({
    resolver: zodResolver(editMentorSchema),
    mode: 'onBlur',
  });

  useEffect(() => {
    const token = getStoredToken();
    if (!token) return;

    setFetchLoading(true);
    setFetchError(null);

    Promise.all([getMentorById(mentorId, token), getMentorProfilePicture(mentorId, token)])
      .then(([fetchedMentor, pictureUrl]) => {
        if (!fetchedMentor) {
          setFetchError(`Mentor with ID ${mentorId} not found`);
          return;
        }
        setMentor(fetchedMentor);
        reset(buildDefaultValues(fetchedMentor));
        if (pictureUrl) {
          setProfilePictureUrl(pictureUrl);
        }
      })
      .catch((e: unknown) => {
        setFetchError(e instanceof Error ? e.message : 'Failed to load mentor data');
      })
      .finally(() => setFetchLoading(false));
  }, [mentorId, reset]);

  const transformFormData = (data: EditMentorFormData) => ({
    fullName: data.fullName.trim(),
    position: data.position.trim(),
    email: data.email.trim(),
    slackDisplayName: data.slackDisplayName.trim(),
    country: {
      countryCode: data.country?.countryCode,
      countryName: data.country?.countryName,
    },
    city: data.city.trim(),
    companyName: (data.companyName ?? '').trim(),
    memberTypes: ['MENTOR'],
    network: data.network,
    bio: data.bio.trim(),
    calendlyLink: (data.calendlyLink ?? '').trim(),
    spokenLanguages: data.spokenLanguages,
    skills: {
      yearsExperience: Number(data.yearsExperience),
      areas: data.technicalAreas,
      languages: data.programmingLanguages,
      mentorshipFocus: data.mentorshipFocus,
    },
    menteeSection: {
      idealMentee: data.idealMentee.trim(),
      additional: (data.additionalInfo ?? '').trim(),
      longTerm: data.mentorshipType.includes('LONG_TERM')
        ? { numMentee: data.longTermNumMentee, hours: data.longTermHours }
        : null,
      adHoc: data.mentorshipType.includes('AD_HOC')
        ? data.monthAvailability
            .filter((m) => m.enabled && m.hours > 0)
            .map((m) => ({ month: m.month, hours: m.hours }))
        : [],
    },
    resources: {
      books: (data.books ?? '')
        .split('\n')
        .map((b) => b.trim())
        .filter(Boolean),
      links: (data.links ?? [])
        .map((link) => ({ title: (link.title ?? '').trim(), uri: (link.uri ?? '').trim() }))
        .filter((link) => link.uri !== ''),
    },
  });

  const handleProfilePictureUpload = async (file: File) => {
    if (operationInProgress.current) return;

    const token = getStoredToken();
    if (!token) {
      setApiError('Authentication token not found. Please login again.');
      return;
    }

    operationInProgress.current = true;
    const previousUrl = profilePictureUrl;
    const previewUrl = URL.createObjectURL(file);
    setProfilePictureUrl(previewUrl);

    setProfilePictureUploading(true);
    setApiError(null);

    try {
      const link = await uploadMentorProfilePicture(mentorId, file, token);
      setProfilePictureUrl(link || previousUrl);
    } catch (e: unknown) {
      setProfilePictureUrl(previousUrl);
      setApiError(e instanceof Error ? e.message : 'Failed to upload profile picture');
    } finally {
      URL.revokeObjectURL(previewUrl);
      setProfilePictureUploading(false);
      operationInProgress.current = false;
    }
  };

  const onSubmit = async (data: EditMentorFormData) => {
    if (operationInProgress.current) return;

    operationInProgress.current = true;
    setLoading(true);
    setApiError(null);
    setSuccessMessage(null);
    setAdHocWarning(null);

    const hasAdHoc = data.mentorshipType.includes('AD_HOC');
    const hasEnabledMonth = data.monthAvailability.some((m) => m.enabled && m.hours > 0);

    if (hasAdHoc && !hasEnabledMonth) {
      setAdHocWarning('Please mark at least one month as available before saving.');
      setLoading(false);
      operationInProgress.current = false;
      return;
    }

    try {
      const token = getStoredToken();
      if (!token) {
        setApiError('Authentication token not found. Please login again.');
        setLoading(false);
        return;
      }

      await apiFetch(`/api/platform/v1/mentors/${mentorId}`, {
        method: 'PUT',
        body: transformFormData(data),
        token,
      });

      trackEvent('admin_entity_save', {
        entity: 'mentor_profile',
        action: 'update',
        status: 'success',
      });
      setSuccessMessage('Profile updated successfully!');
    } catch (e: unknown) {
      trackEvent('admin_entity_save', {
        entity: 'mentor_profile',
        action: 'update',
        status: 'error',
      });
      setApiError(e instanceof Error ? e.message : 'Failed to update profile');
    } finally {
      setLoading(false);
      operationInProgress.current = false;
      window.scrollTo({ top: 0, behavior: 'smooth' });
    }
  };

  const onInvalid = (formErrors: FieldErrors<EditMentorFormData>) => {
    setSuccessMessage(null);
    const messages = Object.values(formErrors)
      .map((error) => (typeof error?.message === 'string' ? error.message : null))
      .filter((message): message is string => !!message);
    setApiError(
      messages.length > 0
        ? `Please fix the following before saving: ${messages.join('; ')}`
        : 'Please fix the highlighted fields before saving.'
    );
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const SaveButton = ({ fullWidth = false }: { fullWidth?: boolean }) => (
    <Button
      type="submit"
      variant="contained"
      color="primary"
      disabled={loading || fetchLoading || profilePictureUploading}
      startIcon={loading ? <CircularProgress size={20} /> : <SaveIcon />}
      size="large"
      fullWidth={fullWidth}
      sx={fullWidth ? { py: 1.5 } : undefined}
    >
      {loading ? 'Saving...' : 'Save Profile'}
    </Button>
  );

  if (fetchLoading) {
    return (
      <Box display="flex" justifyContent="center" mt={6}>
        <CircularProgress />
      </Box>
    );
  }

  if (fetchError) {
    return (
      <Alert severity="error" sx={{ mt: 2 }}>
        {fetchError}
      </Alert>
    );
  }

  return (
    <form onSubmit={handleSubmit(onSubmit, onInvalid)} noValidate>
      <Paper sx={{ p: 3, mb: 3 }}>
        <Box
          sx={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
          }}
        >
          <Box>
            <Typography variant="h5" sx={{ fontWeight: 600 }}>
              Profile Editor
            </Typography>
            <Typography variant="body2" color="text.secondary">
              Update profile information
            </Typography>
          </Box>
          <SaveButton />
        </Box>
      </Paper>

      {successMessage && (
        <Alert severity="success" sx={{ mb: 3 }} onClose={() => setSuccessMessage(null)}>
          {successMessage}
        </Alert>
      )}
      {apiError && (
        <Alert severity="error" sx={{ mb: 3 }} onClose={() => setApiError(null)}>
          {apiError}
        </Alert>
      )}

      <Stack spacing={3}>
        <ProfilePictureSection
          fullName={mentor?.fullName ?? ''}
          imageUrl={profilePictureUrl}
          onPictureChange={handleProfilePictureUpload}
          uploading={profilePictureUploading}
          saving={loading}
        />
        <PersonalInfoSection control={control} errors={errors} />
        <BioSection control={control} errors={errors} />
        <SkillsSection control={control} errors={errors} />
        <MentorshipAvailabilitySection
          control={control}
          errors={errors}
          setValue={setValue}
          adHocError={adHocWarning}
        />
        <ResourcesSection control={control} />
      </Stack>

      <Box sx={{ mt: 3 }}>
        <SaveButton fullWidth />
      </Box>
    </form>
  );
}
