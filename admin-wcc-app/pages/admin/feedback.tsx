import { useEffect, useState } from 'react';

import { Alert, Box, Button, CircularProgress, Divider, Typography } from '@mui/material';
import Link from 'next/link';
import Router from 'next/router';
import AdminLayout from '@/components/AdminLayout';
import { useAuth } from '@/components/AuthProvider';
import FeedbackListSection from '@/components/feedback/FeedbackListSection';
import FeedbackReview from '@/components/feedback/FeedbackReview';
import { getErrorMessage } from '@/lib/api';
import { getStoredToken, isTokenExpired } from '@/lib/auth';
import { COMMUNITY_FEEDBACK_TYPES, MENTORSHIP_FEEDBACK_TYPES } from '@/lib/feedbackTypes';
import { getReceivedFeedback, getSentFeedback } from '@/services/feedbackService';
import { getPublishedCycles } from '@/services/mentorshipService';
import { Feedback } from '@/types/feedback';
import { MentorshipCycle } from '@/types/mentorship';

/**
 * Feedback hub with:
 * 1. Personal feedback sections (read-only sent feedback for members, received reviews for mentors)
 * 2. Role-separated moderation sections for Mentorship Admins and Website/Community Leaders.
 */
export default function FeedbackPage() {
  const { token, member, roles } = useAuth();
  const [cycles, setCycles] = useState<MentorshipCycle[]>([]);
  const [sentItems, setSentItems] = useState<Feedback[]>([]);
  const [receivedItems, setReceivedItems] = useState<Feedback[]>([]);
  const [loadingCycles, setLoadingCycles] = useState(true);
  const [loadingSent, setLoadingSent] = useState(true);
  const [loadingReceived, setLoadingReceived] = useState(false);
  const [cyclesError, setCyclesError] = useState<string | null>(null);
  const [sentError, setSentError] = useState<string | null>(null);
  const [receivedError, setReceivedError] = useState<string | null>(null);

  const profileLoading = !member && roles.length === 0;
  const isAdmin = roles.includes('ADMIN');
  const isMentorshipAdmin = roles.includes('MENTORSHIP_ADMIN');
  const isLeader = roles.includes('LEADER');
  const isMentor = roles.includes('MENTOR');

  const canModerateMentorship = isAdmin || isMentorshipAdmin;
  const canModerateCommunity = isAdmin || isLeader;
  const showReceivedSection = isMentor;

  useEffect(() => {
    const storedToken = getStoredToken();
    if (!storedToken || isTokenExpired(storedToken)) Router.replace('/login');
  }, []);

  useEffect(() => {
    if (!token) return;
    setLoadingCycles(true);
    getPublishedCycles(token)
      .then((data) => setCycles(data))
      .catch((error: unknown) =>
        setCyclesError(getErrorMessage(error, 'Failed to load mentorship cycles'))
      )
      .finally(() => setLoadingCycles(false));
  }, [token]);

  useEffect(() => {
    if (!token) return;
    if (!member?.id) {
      setSentItems([]);
      setLoadingSent(false);
      return;
    }
    setLoadingSent(true);
    setSentError(null);
    getSentFeedback(token)
      .then((data) => setSentItems(data))
      .catch((error: unknown) =>
        setSentError(getErrorMessage(error, 'Failed to load your sent feedback'))
      )
      .finally(() => setLoadingSent(false));
  }, [member?.id, token]);

  useEffect(() => {
    if (!token || !showReceivedSection || !member?.id) {
      setReceivedItems([]);
      setLoadingReceived(false);
      return;
    }
    setLoadingReceived(true);
    setReceivedError(null);
    getReceivedFeedback(token)
      .then((data) => setReceivedItems(data))
      .catch((error: unknown) =>
        setReceivedError(getErrorMessage(error, 'Failed to load mentor feedback'))
      )
      .finally(() => setLoadingReceived(false));
  }, [member?.id, showReceivedSection, token]);

  return (
    <AdminLayout>
      <Box
        display="flex"
        alignItems="center"
        justifyContent="space-between"
        flexWrap="wrap"
        gap={2}
        mb={3}
      >
        <Box>
          <Typography variant="h4">Feedback</Typography>
          <Typography variant="body2" color="text.secondary">
            View the feedback you sent and track its review status. To submit new feedback, use the
            form on the Home page.
          </Typography>
        </Box>
        <Button component={Link} href="/admin" variant="contained">
          Share new feedback
        </Button>
      </Box>

      {cyclesError && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {cyclesError}
        </Alert>
      )}

      {profileLoading || loadingCycles || !token ? (
        <Box display="flex" justifyContent="center" mt={4}>
          <CircularProgress />
        </Box>
      ) : (
        <>
          {member?.id ? (
            <FeedbackListSection
              title="Feedback you sent"
              subtitle="Read-only history of feedback you submitted and its publication status."
              emptyMessage="You have not sent any feedback yet."
              items={sentItems}
              cycles={cycles}
              loading={loadingSent}
              error={sentError}
              mode="sent"
            />
          ) : (
            <Alert severity="info" sx={{ mb: 3 }}>
              Your account is not linked to a member profile, so personal sent feedback is not
              available.
            </Alert>
          )}

          {showReceivedSection && member?.id && (
            <FeedbackListSection
              title="Feedback received as a mentor"
              subtitle="Approved reviews from your mentees."
              emptyMessage="You have not received any approved mentor feedback yet."
              items={receivedItems}
              cycles={cycles}
              loading={loadingReceived}
              error={receivedError}
              mode="received"
            />
          )}

          {(canModerateMentorship || canModerateCommunity) && <Divider sx={{ my: 4 }} />}

          {canModerateMentorship && (
            <FeedbackReview
              token={token}
              cycles={cycles}
              title="Mentorship feedback"
              subtitle="Managed by Mentorship Administrators — review mentor reviews and mentorship programme feedback."
              allowedTypes={MENTORSHIP_FEEDBACK_TYPES}
            />
          )}

          {canModerateCommunity && (
            <FeedbackReview
              token={token}
              cycles={cycles}
              title="Website & community feedback"
              subtitle="Managed by Website & Community Administrators — review general community and website feedback."
              allowedTypes={COMMUNITY_FEEDBACK_TYPES}
            />
          )}
        </>
      )}
    </AdminLayout>
  );
}
