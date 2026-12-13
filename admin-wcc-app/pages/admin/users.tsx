import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Paper, Typography } from '@mui/material';
import AdminLayout from '@/components/AdminLayout';
import { apiFetch, getErrorMessage } from '@/lib/api';
import { getStoredToken, isTokenExpired } from '@/lib/auth';
import { useRouter } from 'next/router';

interface UserDto {
  id?: string;
  email: string;
  roles?: string[];
}

const USERS_PATH = '/api/auth/users';

/**
 * Admin page listing the users returned by the backend.
 *
 * Create and delete are not offered because the backend exposes only
 * `GET /api/auth/users` and `PUT /api/auth/users/{userId}/roles`.
 */
export default function UsersPage() {
  const router = useRouter();
  const [items, setItems] = useState<UserDto[]>([]);
  const [error, setError] = useState<string | null>(null);

  const loadUsers = useCallback(async (authToken: string) => {
    try {
      const data = await apiFetch<UserDto[]>(USERS_PATH, { token: authToken });
      setItems(data || []);
    } catch (error: unknown) {
      setError(getErrorMessage(error, 'Failed to load users'));
    }
  }, []);

  useEffect(() => {
    const storedToken = getStoredToken();
    if (!storedToken || isTokenExpired(storedToken)) router.replace('/login');
    else loadUsers(storedToken);
  }, [loadUsers, router]);

  return (
    <AdminLayout>
      <Paper sx={{ p: 3 }}>
        <Typography variant="h5" gutterBottom>
          Users
        </Typography>
        {error && (
          <Alert severity="error" sx={{ mb: 2 }}>
            {error}
          </Alert>
        )}
        <Box>
          {items.map((u) => (
            <Paper key={u.id} sx={{ p: 2, mb: 1 }}>
              <Typography>{u.email}</Typography>
              <Typography variant="caption" color="text.secondary">
                {u.roles?.join(', ')}
              </Typography>
            </Paper>
          ))}
        </Box>
      </Paper>
    </AdminLayout>
  );
}
