/**
 * Single source of truth for who may open which admin page and who may see which action.
 *
 * The backend enforces the same rules on every API call; these checks exist so that a user is
 * never shown a page or a button that the backend would refuse. Keep them aligned with the
 * `@RequiresRole` / `@RequiresPermission` annotations of the endpoints each page calls.
 */

export const ROLES = {
  ADMIN: 'ADMIN',
  MENTORSHIP_ADMIN: 'MENTORSHIP_ADMIN',
  LEADER: 'LEADER',
  MENTOR: 'MENTOR',
} as const;

const { ADMIN, MENTORSHIP_ADMIN, LEADER, MENTOR } = ROLES;

/** Roles that manage community data (backend permission MEMBER_WRITE). */
const STAFF = [ADMIN, MENTORSHIP_ADMIN, LEADER] as const;
/** Roles that run the mentorship programme (backend permission MATCH_MANAGE / cycle endpoints). */
const MENTORSHIP_STAFF = [ADMIN, MENTORSHIP_ADMIN] as const;
/** Roles that manage user accounts (backend permission USER_WRITE). */
const USER_MANAGERS = [ADMIN, LEADER] as const;

/** Path under which every page requires an authenticated session. */
export const ADMIN_ROOT = '/admin';

/** Admin pages open to every signed-in user; they adapt their content to the user's roles. */
export const SIGNED_IN_ROUTES: readonly string[] = [ADMIN_ROOT, '/admin/feedback'];

/**
 * Roles allowed on each admin route. A rule covers the route itself and everything below it;
 * the most specific rule wins. Any admin route not covered here is denied, so a new page must
 * be registered before anyone can open it.
 */
export const ROUTE_ROLES: Readonly<Record<string, readonly string[]>> = {
  '/admin/mentor/profile': [MENTOR],
  '/admin/mentor': [ADMIN, MENTOR],
  '/admin/mentors/create': STAFF,
  '/admin/mentors/[id]': MENTORSHIP_STAFF,
  '/admin/mentors': STAFF,
  '/admin/members': STAFF,
  '/admin/mentees': MENTORSHIP_STAFF,
  '/admin/mentorship': MENTORSHIP_STAFF,
  '/admin/users': USER_MANAGERS,
};

/** Roles allowed to see each restricted action. */
export const ACTION_ROLES = {
  createMember: STAFF,
  resetPassword: USER_MANAGERS,
  approveMentor: MENTORSHIP_STAFF,
  editMentor: MENTORSHIP_STAFF,
} as const satisfies Record<string, readonly string[]>;

export type RestrictedAction = keyof typeof ACTION_ROLES;

export function hasAnyRole(userRoles: readonly string[], allowed: readonly string[]): boolean {
  return allowed.some((role) => userRoles.includes(role));
}

function isDynamicSegment(segment: string): boolean {
  return segment.startsWith('[') && segment.endsWith(']');
}

function splitSegments(path: string): string[] {
  return path.split('/').filter(Boolean);
}

/**
 * Returns a positive specificity score if `pathname` is equal to or nested under `route`,
 * supporting Next.js dynamic segments like `[id]`. Exact segments score higher than dynamic ones
 * so static siblings (e.g. `/admin/mentors/create`) beat dynamic routes (`/admin/mentors/[id]`).
 */
function matchSpecificity(pathname: string, route: string): number {
  const pathSegments = splitSegments(pathname);
  const routeSegments = splitSegments(route);
  if (pathSegments.length < routeSegments.length) return -1;

  let exactMatches = 0;
  for (let i = 0; i < routeSegments.length; i++) {
    const ruleSeg = routeSegments[i];
    const pathSeg = pathSegments[i];
    if (ruleSeg === pathSeg) {
      exactMatches += 1;
    } else if (!isDynamicSegment(ruleSeg)) {
      return -1;
    }
  }
  return exactMatches * 1000 + routeSegments.length;
}

function isWithin(pathname: string, route: string): boolean {
  return matchSpecificity(pathname, route) >= 0;
}

/** Whether the path is part of the admin area and therefore needs a session. */
export function isProtectedRoute(pathname: string): boolean {
  return isWithin(pathname, ADMIN_ROOT);
}

/**
 * Whether a user with the given roles may open the page. Pages outside the admin area are
 * public. Pages in {@link SIGNED_IN_ROUTES} are open to any signed-in user; every other admin
 * page needs a matching rule in {@link ROUTE_ROLES}.
 */
export function canAccessRoute(pathname: string, userRoles: readonly string[]): boolean {
  const path = pathname.split(/[?#]/)[0].replace(/\/+$/, '') || '/';
  if (!isProtectedRoute(path)) return true;
  if (SIGNED_IN_ROUTES.includes(path)) return true;

  const rule = Object.keys(ROUTE_ROLES)
    .map((route) => ({ route, score: matchSpecificity(path, route) }))
    .filter(({ score }) => score >= 0)
    .sort((a, b) => b.score - a.score)[0]?.route;

  return rule !== undefined && hasAnyRole(userRoles, ROUTE_ROLES[rule]);
}

export function canPerform(action: RestrictedAction, userRoles: readonly string[]): boolean {
  return hasAnyRole(userRoles, ACTION_ROLES[action]);
}
