import { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Paper,
  TextField,
  Typography,
} from '@mui/material';
import AdminLayout from '@/components/AdminLayout';
import { useAuth } from '@/components/AuthProvider';
import MentorCard from '@/components/mentors/MentorCard';
import { canPerform } from '@/lib/access';
import { approveMentor, getMentors, rejectMentor } from '@/services/mentorService';
import { MentorItem } from '@/types/mentor';
import { getErrorMessage } from '@/lib/api';
import { trackEvent } from '@/lib/analytics';
import { getStoredToken, isTokenExpired } from '@/lib/auth';
import { useRouter } from 'next/router';

const MAX_REJECTION_REASON_LENGTH = 250;

export default function MentorsPage() {
  const router = useRouter();
  const { roles } = useAuth();
  const canApproveMentor = canPerform('approveMentor', roles);
  const canEditMentor = canPerform('editMentor', roles);
  const [items, setItems] = useState<MentorItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const [approveTarget, setApproveTarget] = useState<MentorItem | null>(null);

  const [rejectDialogOpen, setRejectDialogOpen] = useState(false);
  const [rejectReason, setRejectReason] = useState('');
  const [rejectTarget, setRejectTarget] = useState<MentorItem | null>(null);

  const loadData = useCallback(async () => {
    const token = getStoredToken();
    if (!token || isTokenExpired(token)) {
      router.replace('/login');
      return;
    }
    setLoading(true);
    setError(null);
    try {
      setItems(await getMentors(token));
    } catch (e: unknown) {
      setError(getErrorMessage(e, 'Failed to load mentors'));
    } finally {
      setLoading(false);
    }
  }, [router]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  function updateMentorStatus(mentorId: MentorItem['id'], profileStatus: string) {
    setItems((prev) =>
      prev.map((mentor) => (mentor.id === mentorId ? { ...mentor, profileStatus } : mentor))
    );
  }

  function openApproveDialog(mentor: MentorItem, event: React.MouseEvent) {
    event.stopPropagation();
    setActionError(null);
    setApproveTarget(mentor);
  }

  function closeApproveDialog() {
    setApproveTarget(null);
  }

  async function handleApproveConfirm() {
    if (!approveTarget || submitting) return;
    const token = getStoredToken();
    if (!token) {
      setActionError('Authentication token not found. Please login again.');
      return;
    }
    setSubmitting(true);
    setActionError(null);
    try {
      const updated = await approveMentor(approveTarget.id, token);
      trackEvent('mentor_review_action', { action: 'approve', status: 'success' });
      updateMentorStatus(approveTarget.id, updated?.profileStatus ?? 'ACTIVE');
      setSuccessMessage(`Mentor ${approveTarget.fullName} approved successfully.`);
      closeApproveDialog();
    } catch (e: unknown) {
      trackEvent('mentor_review_action', { action: 'approve', status: 'error' });
      setActionError(getErrorMessage(e, 'Failed to approve mentor'));
    } finally {
      setSubmitting(false);
    }
  }

  function openRejectDialog(mentor: MentorItem, event: React.MouseEvent) {
    event.stopPropagation();
    setActionError(null);
    setRejectTarget(mentor);
    setRejectReason('');
    setRejectDialogOpen(true);
  }

  function closeRejectDialog() {
    setRejectDialogOpen(false);
    setRejectTarget(null);
    setRejectReason('');
  }

  async function handleRejectConfirm() {
    if (!rejectTarget || submitting) return;
    const reason = rejectReason.trim();
    if (!reason || reason.length > MAX_REJECTION_REASON_LENGTH) return;
    const token = getStoredToken();
    if (!token) {
      setActionError('Authentication token not found. Please login again.');
      return;
    }
    setSubmitting(true);
    setActionError(null);
    try {
      const updated = await rejectMentor(rejectTarget.id, reason, token);
      trackEvent('mentor_review_action', { action: 'reject', status: 'success' });
      updateMentorStatus(rejectTarget.id, updated?.profileStatus ?? 'REJECTED');
      setSuccessMessage(`Mentor ${rejectTarget.fullName} rejected successfully.`);
      closeRejectDialog();
    } catch (e: unknown) {
      trackEvent('mentor_review_action', { action: 'reject', status: 'error' });
      setActionError(getErrorMessage(e, 'Failed to reject mentor'));
    } finally {
      setSubmitting(false);
    }
  }

  const rejectReasonValid =
    rejectReason.trim().length > 0 && rejectReason.trim().length <= MAX_REJECTION_REASON_LENGTH;

  return (
    <AdminLayout>
      <Paper sx={{ p: 3 }}>
        <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 2 }}>
          <Typography variant="h5">Mentors</Typography>
          <Button
            variant="contained"
            color="primary"
            onClick={() => router.push('/admin/mentors/create')}
          >
            Create New Mentor
          </Button>
        </Box>

        {error && (
          <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>
            {error}
          </Alert>
        )}

        {actionError && (
          <Alert severity="error" sx={{ mb: 2 }} onClose={() => setActionError(null)}>
            {actionError}
          </Alert>
        )}

        {successMessage && (
          <Alert severity="success" sx={{ mb: 2 }} onClose={() => setSuccessMessage(null)}>
            {successMessage}
          </Alert>
        )}

        {loading ? (
          <Box display="flex" justifyContent="center" mt={4}>
            <CircularProgress />
          </Box>
        ) : (
          <Box>
            {items.map((m) => (
              <Box key={m.id} sx={{ position: 'relative' }}>
                <Box
                  onClick={canEditMentor ? () => router.push(`/admin/mentors/${m.id}`) : undefined}
                  sx={
                    canEditMentor ? { cursor: 'pointer', '&:hover': { boxShadow: 3 } } : undefined
                  }
                >
                  <MentorCard mentor={m} />
                </Box>
                {canApproveMentor && m.profileStatus === 'PENDING' && (
                  <Box
                    sx={{
                      display: 'flex',
                      gap: 1,
                      justifyContent: 'flex-end',
                      mt: -1,
                      mb: 2,
                      mr: 2,
                    }}
                  >
                    <Button
                      size="small"
                      variant="contained"
                      color="success"
                      disabled={submitting}
                      onClick={(e) => openApproveDialog(m, e)}
                    >
                      Approve
                    </Button>
                    <Button
                      size="small"
                      variant="contained"
                      color="error"
                      disabled={submitting}
                      onClick={(e) => openRejectDialog(m, e)}
                    >
                      Reject
                    </Button>
                  </Box>
                )}
              </Box>
            ))}
            {items.length === 0 && !error && (
              <Typography color="text.secondary">No mentors found.</Typography>
            )}
          </Box>
        )}
      </Paper>

      <Dialog open={approveTarget !== null} onClose={closeApproveDialog} maxWidth="sm" fullWidth>
        <DialogTitle>Approve Mentor</DialogTitle>
        <DialogContent>
          <Typography variant="body2" sx={{ mb: 1 }}>
            Approve mentor: <strong>{approveTarget?.fullName}</strong>
          </Typography>
          <Typography variant="body2" color="text.secondary">
            This will set the mentor status to ACTIVE and allow them to be matched with mentees.
            Please review the mentor details before confirming.
          </Typography>
        </DialogContent>
        <DialogActions>
          <Button onClick={closeApproveDialog} disabled={submitting}>
            Cancel
          </Button>
          <Button
            onClick={handleApproveConfirm}
            variant="contained"
            color="success"
            disabled={submitting}
          >
            {submitting ? <CircularProgress size={18} /> : 'Confirm Approve'}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog open={rejectDialogOpen} onClose={closeRejectDialog} maxWidth="sm" fullWidth>
        <DialogTitle>Reject Mentor</DialogTitle>
        <DialogContent>
          <Typography variant="body2" sx={{ mb: 1 }}>
            Rejecting: <strong>{rejectTarget?.fullName}</strong>
          </Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            This will set the mentor status to REJECTED. A reason is required.
          </Typography>
          <TextField
            autoFocus
            label="Reason for rejection"
            fullWidth
            multiline
            rows={3}
            value={rejectReason}
            onChange={(e) => setRejectReason(e.target.value)}
            inputProps={{ maxLength: MAX_REJECTION_REASON_LENGTH }}
            helperText={`${rejectReason.length}/${MAX_REJECTION_REASON_LENGTH}`}
            sx={{ mt: 1 }}
          />
        </DialogContent>
        <DialogActions>
          <Button onClick={closeRejectDialog} disabled={submitting}>
            Cancel
          </Button>
          <Button
            onClick={handleRejectConfirm}
            variant="contained"
            color="error"
            disabled={!rejectReasonValid || submitting}
          >
            {submitting ? <CircularProgress size={18} /> : 'Confirm Reject'}
          </Button>
        </DialogActions>
      </Dialog>
    </AdminLayout>
  );
}
