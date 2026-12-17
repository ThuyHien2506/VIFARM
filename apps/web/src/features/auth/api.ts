import { ApiError, apiRequest } from '../../shared/api/http';

export type ManagerProfile = {
  id: string;
  email: string;
  fullName: string;
  role: 'MANAGER';
};

export type ManagerSession = {
  profile: ManagerProfile;
  csrfToken: string;
};

export class AuthenticationError extends Error {
  constructor(public readonly kind: 'invalid' | 'unavailable') {
    super(kind);
  }
}

async function fetchCsrfToken(): Promise<string> {
  const response = await fetch('/api/auth/csrf', { credentials: 'same-origin', cache: 'no-store' });
  if (!response.ok) throw new AuthenticationError('unavailable');
  const body = (await response.json()) as { token: string };
  return body.token;
}

export async function restoreManagerSession(): Promise<ManagerSession | null> {
  try {
    window.localStorage.removeItem('vifarm.manager.session.v1');
  } catch {
    // The previous Basic Auth value is no longer used.
  }
  try {
    const profile = await apiRequest<ManagerProfile>('/api/auth/me', '');
    const csrfToken = await fetchCsrfToken();
    return { profile, csrfToken };
  } catch (cause) {
    if (cause instanceof ApiError && cause.status === 401) return null;
    throw cause;
  }
}

export async function authenticateManager(email: string, password: string): Promise<ManagerSession> {
  const csrfToken = await fetchCsrfToken();
  let response: Response;
  try {
    response = await fetch('/api/auth/login', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrfToken },
      body: JSON.stringify({ email, password }),
    });
  } catch {
    throw new AuthenticationError('unavailable');
  }
  if (response.status === 401 || response.status === 403) throw new AuthenticationError('invalid');
  if (!response.ok) throw new AuthenticationError('unavailable');
  const profile = (await response.json()) as ManagerProfile;
  if (profile.role !== 'MANAGER') throw new AuthenticationError('unavailable');
  return { profile, csrfToken: await fetchCsrfToken() };
}

export async function signOutManager(csrfToken: string): Promise<void> {
  await apiRequest<void>('/api/auth/logout', csrfToken, { method: 'POST' });
}
