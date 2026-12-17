import { Button } from '../../shared/components/Button';
import { TopBar } from '../../shared/components/TopBar';
import vi from '../../locales/vi.json';

type LandingPageProps = {
  onSignIn: () => void;
  signedIn?: boolean;
};

export function LandingPage({ onSignIn, signedIn = false }: LandingPageProps) {
  return (
    <div className="landing-page">
      <TopBar
        actions={
          <>
            <Button variant="secondary" onClick={onSignIn}>
              {signedIn ? vi.landing.openDashboard : vi.login.signIn}
            </Button>
            <Button
              variant="secondary"
              disabled
              title={vi.landing.signUpUnavailable}
            >
              {vi.landing.signUp}
            </Button>
          </>
        }
      />
      <main className="landing-main">
        <div className="landing-content">
          <span className="landing-kicker">{vi.landing.kicker}</span>
          <h1>{vi.landing.title}</h1>
          <p>{vi.landing.description}</p>
        </div>
      </main>
    </div>
  );
}
