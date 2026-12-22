import React from 'react';
import { AppBar, Button, Container, Stack, Toolbar, Typography } from '@mui/material';
import Link from 'next/link';
import { useAuth } from '@/components/AuthProvider';
import { canAccessRoute, ROLES } from '@/lib/access';

interface NavItem {
  label: string;
  href: string;
  /** Extra condition on top of route access, for links that are only meaningful to some roles. */
  showFor?: (roles: string[]) => boolean;
}

const isMentor = (roles: string[]) => roles.includes(ROLES.MENTOR);

const NAV_ITEMS: NavItem[] = [
  { label: 'Home', href: '/admin' },
  { label: 'Mentor Dashboard', href: '/admin/mentor', showFor: isMentor },
  { label: 'My Profile', href: '/admin/mentor/profile', showFor: isMentor },
  { label: 'Mentors', href: '/admin/mentors' },
  { label: 'Members', href: '/admin/members' },
  { label: 'Mentees', href: '/admin/mentees' },
  { label: 'Mentorship', href: '/admin/mentorship' },
  { label: 'Cycles', href: '/admin/mentorship/cycles' },
  { label: 'Users', href: '/admin/users' },
  { label: 'Feedback', href: '/admin/feedback' },
];

export default function AdminLayout({ children }: { children: React.ReactNode }) {
  const { logout, roles } = useAuth();

  const visibleItems = NAV_ITEMS.filter(
    (item) => canAccessRoute(item.href, roles) && (!item.showFor || item.showFor(roles))
  );

  return (
    <>
      <AppBar position="static" color="primary">
        <Toolbar>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>
            WCC Admin
          </Typography>
          <Stack direction="row" spacing={2}>
            {visibleItems.map((item) => (
              <Button key={item.href} component={Link} href={item.href} color="inherit">
                {item.label}
              </Button>
            ))}
            <Button onClick={logout} color="inherit">
              Logout
            </Button>
          </Stack>
        </Toolbar>
      </AppBar>
      <Container sx={{ my: 4 }}>{children}</Container>
    </>
  );
}
