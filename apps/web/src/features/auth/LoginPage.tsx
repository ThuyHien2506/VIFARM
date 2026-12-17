import { useState, type FormEvent } from 'react';
import { Button } from '../../shared/components/Button';
import { FormField } from '../../shared/components/FormField';
import { TopBar } from '../../shared/components/TopBar';
import { AuthenticationError, authenticateManager, type ManagerSession } from './api';
import vi from '../../locales/vi.json';

type LoginPageProps = {
  onSuccess: (session: ManagerSession) => void;
  onBack: () => void;
  initialError?: string;
};

export function LoginPage({ onSuccess, onBack, initialError = '' }: LoginPageProps) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [pending, setPending] = useState(false);
  const [error, setError] = useState(initialError);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;
    setError('');
    setPending(true);
    try {
      const session = await authenticateManager(email.trim(), password);
      setPassword('');
      onSuccess(session);
    } catch (cause) {
      setError(
        cause instanceof AuthenticationError && cause.kind === 'invalid'
          ? vi.login.invalidCredentials
          : vi.login.serviceUnavailable
      );
    } finally {
      setPending(false);
    }
  }

  return (
    <div className="login-page">
      <TopBar
        onBrandClick={onBack}
        actions={
          <>
            <span className="vf-topbar-caption">{vi.login.noAccount}</span>
            <Button
              variant="secondary"
              disabled
              title={vi.landing.signUpUnavailable}
            >
              {vi.login.signUp}
            </Button>
          </>
        }
      />

      <main className="login-main">
        <section className="login-card" aria-labelledby="login-heading">
          <h1 id="login-heading">{vi.login.title}</h1>
          <form className="login-form" onSubmit={handleSubmit}>
            <FormField
              id="email"
              label={vi.login.email}
              type="email"
              autoComplete="username"
              inputMode="email"
              required
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              placeholder={vi.login.emailPlaceholder}
              disabled={pending}
            />

            <FormField
              id="password"
              label={vi.login.password}
              type="password"
              autoComplete="current-password"
              required
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              placeholder={vi.login.passwordPlaceholder}
              disabled={pending}
            />

            <button className="forgot-password" type="button" disabled>
              {vi.login.forgotPassword}
            </button>

            {error && (
              <p className="form-error" role="alert">
                {error}
              </p>
            )}

            <Button type="submit" fullWidth disabled={pending}>
              {pending ? vi.login.signingIn : vi.login.signIn}
            </Button>
          </form>

        </section>
      </main>
    </div>
  );
}
