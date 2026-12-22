import fs from 'fs';
import path from 'path';
import { canAccessRoute, canPerform, ROUTE_ROLES, SIGNED_IN_ROUTES } from '@/lib/access';

/** Lists every page route under pages/admin, e.g. `/admin/mentors/[id]`. */
function adminPageRoutes(
  dir = path.join(__dirname, '../../pages/admin'),
  base = '/admin'
): string[] {
  return fs.readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    if (entry.isDirectory())
      return adminPageRoutes(path.join(dir, entry.name), `${base}/${entry.name}`);
    if (!/\.tsx?$/.test(entry.name)) return [];
    const name = entry.name.replace(/\.tsx?$/, '');
    return [name === 'index' ? base : `${base}/${name}`];
  });
}

describe('access rules', () => {
  describe('Given the admin route table', () => {
    it.each([
      ['/admin/members', ['MENTOR'], false],
      ['/admin/members/create', ['MENTOR'], false],
      ['/admin/mentors', ['MENTOR'], false],
      ['/admin/mentors/[id]', ['MENTOR'], false],
      ['/admin/mentors/[id]', ['LEADER'], false],
      ['/admin/mentors/42', ['LEADER'], false],
      ['/admin/mentors', ['LEADER'], true],
      ['/admin/mentors/create', ['LEADER'], true],
      ['/admin/mentors/[id]', ['MENTORSHIP_ADMIN'], true],
      ['/admin/mentors/42', ['ADMIN'], true],
      ['/admin/users', ['MENTOR'], false],
      ['/admin/users', ['MENTORSHIP_ADMIN', 'VIEWER'], false],
      ['/admin/mentees', ['LEADER'], false],
      ['/admin/mentorship/cycles', ['LEADER'], false],
      ['/admin/mentor/profile', ['ADMIN'], false],
      ['/admin/members', ['MENTORSHIP_ADMIN'], true],
      ['/admin/users', ['LEADER'], true],
      ['/admin/users', ['ADMIN'], true],
      ['/admin/mentorship', ['MENTORSHIP_ADMIN'], true],
      ['/admin/mentor', ['MENTOR'], true],
      ['/admin/mentor/profile', ['MENTOR'], true],
      ['/admin', ['VIEWER'], true],
      ['/admin/feedback', ['MENTEE'], true],
      ['/login', [], true],
    ])('when %s is opened with roles %j, then access is %s', (route, roles, expected) => {
      expect(canAccessRoute(route, roles)).toBe(expected);
    });

    it('when a route is not registered, then it is denied even to admins', () => {
      expect(canAccessRoute('/admin/unknown', ['ADMIN'])).toBe(false);
    });

    it('when a route only shares a prefix with a rule, then that rule does not apply', () => {
      expect(canAccessRoute('/admin/mentorsx', ['ADMIN'])).toBe(false);
    });

    it('when listing pages/admin, then every page that is not open to all signed-in users has a rule', () => {
      const unregistered = adminPageRoutes()
        .filter((route) => !SIGNED_IN_ROUTES.includes(route))
        .filter(
          (route) => !Object.keys(ROUTE_ROLES).some((r) => route === r || route.startsWith(`${r}/`))
        );

      expect(unregistered).toEqual([]);
    });
  });

  describe('Given restricted actions', () => {
    it('when a mentorship admin views members, then they may create members but not reset passwords', () => {
      expect(canPerform('createMember', ['MENTORSHIP_ADMIN'])).toBe(true);
      expect(canPerform('resetPassword', ['MENTORSHIP_ADMIN'])).toBe(false);
    });

    it('when a leader views members and mentors, then they may reset passwords but not approve or edit mentors', () => {
      expect(canPerform('resetPassword', ['LEADER'])).toBe(true);
      expect(canPerform('approveMentor', ['LEADER'])).toBe(false);
      expect(canPerform('editMentor', ['LEADER'])).toBe(false);
    });

    it('when a mentorship admin views mentors, then they may approve and edit mentors', () => {
      expect(canPerform('approveMentor', ['MENTORSHIP_ADMIN'])).toBe(true);
      expect(canPerform('editMentor', ['MENTORSHIP_ADMIN'])).toBe(true);
    });

    it('when a mentor views members, then no restricted action is allowed', () => {
      expect(canPerform('createMember', ['MENTOR'])).toBe(false);
      expect(canPerform('resetPassword', ['MENTOR'])).toBe(false);
    });
  });
});
