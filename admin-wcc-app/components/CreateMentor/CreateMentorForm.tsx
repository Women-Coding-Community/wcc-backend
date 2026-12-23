import { useState } from 'react';
import { Button, Box, Alert, CircularProgress } from '@mui/material';
import Grid from '@mui/material/Grid2';
import { useRouter } from 'next/router';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { apiFetch } from '@/lib/api';
import { trackEvent } from '@/lib/analytics';
import { getStoredToken } from '@/lib/auth';
import { mentorSchema, MentorFormData } from './schema';
import BasicInfoSection from './BasicInfoSection';
import ProfileSection from './ProfileSection';
import SkillsSection from './SkillsSection';
import MentorshipSection from './MentorshipSection';
import ImagesSection from './ImagesSection';
import NetworkLinksSection from './NetworkLinksSection';
import ResourcesSection from '@/components/EditMentor/ResourcesSection';

const defaultValues: MentorFormData = {
  fullName: '',
  email: '',
  position: '',
  slackDisplayName: '',
  companyName: '',
  city: '',
  country: null,
  memberTypes: ['MENTOR'],
  profileStatus: 'PENDING',
  bio: '',
  spokenLanguages: [],
  yearsExperience: '',
  technicalAreas: [{ technicalArea: '', proficiencyLevel: 'INTERMEDIATE' }],
  programmingLanguages: [{ language: '', proficiencyLevel: 'INTERMEDIATE' }],
  mentorshipFocus: [],
  mentorshipType: [],
  idealMentee: '',
  additionalInfo: '',
  images: [],
  network: [],
  books: '',
  links: [],
};

export default function CreateMentorForm() {
  const router = useRouter();
  const [loading, setLoading] = useState(false);
  const [apiError, setApiError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<MentorFormData>({
    resolver: zodResolver(mentorSchema),
    defaultValues,
    mode: 'onBlur',
  });

  const transformFormData = (data: MentorFormData) => ({
    fullName: data.fullName.trim(),
    position: data.position.trim(),
    email: data.email.trim(),
    slackDisplayName: data.slackDisplayName.trim(),
    country: {
      countryCode: data.country?.countryCode,
      countryName: data.country?.countryName,
    },
    city: (data.city ?? '').trim(),
    companyName: (data.companyName ?? '').trim(),
    memberTypes: data.memberTypes,
    images: data.images,
    network: data.network,
    profileStatus: data.profileStatus,
    bio: data.bio.trim(),
    spokenLanguages: data.spokenLanguages,
    skills: {
      yearsExperience: Number(data.yearsExperience),
      areas: data.technicalAreas,
      languages: data.programmingLanguages,
      mentorshipFocus: data.mentorshipFocus,
    },
    menteeSection: {
      mentorshipType: data.mentorshipType,
      availability: [],
      idealMentee: data.idealMentee.trim(),
      additional: (data.additionalInfo ?? '').trim(),
    },
    resources: {
      books: (data.books ?? '')
        .split('\n')
        .map((b) => b.trim())
        .filter(Boolean),
      links: (data.links ?? [])
        .map((link) => ({ title: (link.title ?? '').trim(), uri: link.uri.trim() }))
        .filter((link) => link.uri !== ''),
    },
  });

  const onSubmit = async (data: MentorFormData) => {
    setLoading(true);
    setApiError(null);
    setSuccessMessage(null);

    try {
      const token = getStoredToken();
      if (!token) {
        setApiError('Authentication token not found. Please login again.');
        setLoading(false);
        return;
      }

      await apiFetch('/api/platform/v1/mentors', {
        method: 'POST',
        body: transformFormData(data),
        token,
      });

      reset(defaultValues);
      trackEvent('admin_entity_save', { entity: 'mentor', action: 'create', status: 'success' });
      setSuccessMessage('Mentor created successfully!');
    } catch (e: unknown) {
      trackEvent('admin_entity_save', { entity: 'mentor', action: 'create', status: 'error' });
      setApiError(e instanceof Error ? e.message : 'Failed to create mentor');
    } finally {
      setLoading(false);
      window.scrollTo({ top: 0, behavior: 'smooth' });
    }
  };

  const handleCancel = () => router.push('/admin/mentors');

  return (
    <>
      {successMessage && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setSuccessMessage(null)}>
          {successMessage}
        </Alert>
      )}
      {apiError && (
        <Alert severity="error" sx={{ mb: 2 }} onClose={() => setApiError(null)}>
          {apiError}
        </Alert>
      )}
      <form onSubmit={handleSubmit(onSubmit)} noValidate>
        <Grid container spacing={3}>
          <BasicInfoSection control={control} errors={errors} />
          <ProfileSection control={control} errors={errors} />
          <SkillsSection control={control} errors={errors} />
          <MentorshipSection control={control} errors={errors} />
          <ImagesSection control={control} />
          <NetworkLinksSection control={control} />
          <Grid size={12}>
            <ResourcesSection control={control} />
          </Grid>
          <Grid size={12}>
            <Box sx={{ display: 'flex', gap: 2, justifyContent: 'flex-end', mt: 2 }}>
              <Button onClick={handleCancel} disabled={loading} size="large">
                Cancel
              </Button>
              <Button
                type="submit"
                variant="contained"
                color="primary"
                disabled={loading}
                startIcon={loading ? <CircularProgress size={20} /> : null}
                size="large"
              >
                {loading ? 'Creating...' : 'Create Mentor'}
              </Button>
            </Box>
          </Grid>
        </Grid>
      </form>
    </>
  );
}
