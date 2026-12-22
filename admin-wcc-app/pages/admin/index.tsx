import { useEffect, useState } from 'react';

import { Alert, Box, Button, CircularProgress, Paper, Typography } from '@mui/material';
import Link from 'next/link';
import Router from 'next/router';
import AdminLayout from '@/components/AdminLayout';
import { useAuth } from '@/components/AuthProvider';
import FeedbackForm from '@/components/feedback/FeedbackForm';
import { getErrorMessage } from '@/lib/api';
import { getStoredToken, isTokenExpired } from '@/lib/auth';
import { getActiveMentors } from '@/services/mentorService';
import { getPublishedCycles } from '@/services/mentorshipService';
import { MentorItem } from '@/types/mentor';
import { MentorshipCycle } from '@/types/mentorship';

export default function AdminDashboard() {
  const { token, member, roles } = useAuth();
  const [mentors, setMentors] = useState<MentorItem[]>([]);
  const [cycles, setCycles] = useState<MentorshipCycle[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const profileLoading = !member && roles.length === 0;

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
        <Box
          display="flex"
          alignItems="center"
          justifyContent="space-between"
          flexWrap="wrap"
          gap={2}
        >
          <Box>
            <Typography variant="h5" gutterBottom>
              Dashboard
            </Typography>
            <Typography variant="body1" color="text.secondary">
              Welcome {member?.fullName} to Women Coding Community Member Area.
            </Typography>
          </Box>
          <Button component={Link} href="/admin/feedback" variant="outlined">
            View feedback
          </Button>
        </Box>
      </Paper>

      <Paper sx={{ p: 3 }}>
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
          />
        ) : (
          <Alert severity="info">
            Your account is not linked to a member profile, so you cannot send feedback.
          </Alert>
        )}
      </Paper>
    </AdminLayout>
  );
}
