import { useEffect, useState } from 'react';

import { Alert, Box, CircularProgress, Paper, Typography } from '@mui/material';
import Router from 'next/router';
import AdminLayout from '@/components/AdminLayout';
import { useAuth } from '@/components/AuthProvider';
import FeedbackForm from '@/components/feedback/FeedbackForm';
import FeedbackReview from '@/components/feedback/FeedbackReview';
import { getErrorMessage } from '@/lib/api';
import { getStoredToken, isTokenExpired } from '@/lib/auth';
import { getActiveMentors } from '@/services/mentorService';
import { getPublishedCycles } from '@/services/mentorshipService';
import { MentorItem } from '@/types/mentor';
import { MentorshipCycle } from '@/types/mentorship';

/** Lets every signed-in member send feedback, and admins review what was sent. */
export default function FeedbackPage() {
  const { token, member, roles } = useAuth();
  const [mentors, setMentors] = useState<MentorItem[]>([]);
  const [cycles, setCycles] = useState<MentorshipCycle[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [createdCount, setCreatedCount] = useState(0);

  const profileLoading = !member && roles.length === 0;
  const canReview = roles.includes('ADMIN') || roles.includes('MENTORSHIP_ADMIN');

  useEffect(() => {
    const storedToken = getStoredToken();
    if (!storedToken || isTokenExpired(storedToken)) Router.replace('/login');
  }, []);

  useEffect(() => {
    if (!token) return;
    Promise.allSettled([getActiveMentors(token), getPublishedCycles(token)])
      .then(([mentorsResult, cyclesResult]) => {
        if (mentorsResult.status === 'fulfilled') setMentors(mentorsResult.value);
        else setError(getErrorMessage(mentorsResult.reason, 'Failed to load mentors'));
        if (cyclesResult.status === 'fulfilled') setCycles(cyclesResult.value);
        else setError(getErrorMessage(cyclesResult.reason, 'Failed to load mentorship cycles'));
      })
      .finally(() => setLoading(false));
  }, [token]);

  return (
    <AdminLayout>
      <Paper sx={{ p: 3, mb: 3 }}>
        <Typography variant="h5">Share your feedback</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5, mb: 3 }}>
          Tell us about a mentor, the mentorship programme or the community. An admin reviews
          feedback before it is published.
        </Typography>

        {error && (
          <Alert severity="error" sx={{ mb: 2 }}>
            {error}
          </Alert>
        )}

        {loading || profileLoading || !token ? (
          <Box display="flex" justifyContent="center" mt={4}>
            <CircularProgress />
          </Box>
        ) : member?.id ? (
          <FeedbackForm
            token={token}
            reviewerId={Number(member.id)}
            mentors={mentors}
            cycles={cycles}
            onCreated={() => setCreatedCount((count) => count + 1)}
          />
        ) : (
          <Alert severity="info">
            Your account is not linked to a member profile, so you cannot send feedback.
          </Alert>
        )}
      </Paper>

      {token && canReview && <FeedbackReview key={createdCount} token={token} cycles={cycles} />}
    </AdminLayout>
  );
}
