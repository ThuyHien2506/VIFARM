import { ApiError, apiRequest } from '../../shared/api/http';

export type ManagerProfile = {
  id: string;
  email: string;
  fullName: string;
  role: 'MANAGER';
};

export type ManagerSession = {
  profile: ManagerProfile;
  authorization: string;
};

const SESSION_STORAGE_KEY = 'vifarm.manager.session.v1';

export function loadStoredSession(): ManagerSession | null {
  try {
    const raw = window.localStorage.getItem(SESSION_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as ManagerSession;
    if (!parsed?.authorization || !parsed?.profile?.id || parsed.profile.role !== 'MANAGER') {
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

export function saveStoredSession(session: ManagerSession): void {
  try {
    window.localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
  } catch {
    // ignore storage errors
  }
}

export function clearStoredSession(): void {
  try {
    window.localStorage.removeItem(SESSION_STORAGE_KEY);
  } catch {
    // ignore storage errors
  }
}

export class AuthenticationError extends Error {
  constructor(public readonly kind: 'invalid' | 'unavailable') {
    super(kind);
  }
}

function basicAuthorization(email: string, password: string): string {
  const bytes = new TextEncoder().encode(`${email}:${password}`);
  const encoded = btoa(String.fromCharCode(...bytes));
  return `Basic ${encoded}`;
}

export async function authenticateManager(email: string, password: string): Promise<ManagerSession> {
  const authorization = basicAuthorization(email, password);
  let profile: ManagerProfile;
  try {
    profile = await apiRequest<ManagerProfile>('/api/auth/me', authorization);
  } catch (cause) {
    if (cause instanceof ApiError && (cause.status === 401 || cause.status === 403)) {
      throw new AuthenticationError('invalid');
    }
    throw new AuthenticationError('unavailable');
  }
  if (profile.role !== 'MANAGER' || !profile.id || !profile.email) {
    throw new AuthenticationError('unavailable');
  }
  return { profile, authorization };
}
