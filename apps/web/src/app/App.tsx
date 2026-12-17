import { useCallback, useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { LandingPage } from '../features/auth/LandingPage';
import { LoginPage } from '../features/auth/LoginPage';
import {
  type ManagerSession,
  restoreManagerSession,
  signOutManager,
} from '../features/auth/api';
import { MonitoringPage } from '../features/data-risk/MonitoringPage';
import { OverviewPage } from '../features/data-risk/OverviewPage';
import { RiskPage } from '../features/data-risk/RiskPage';
import { type Farm, fetchFarms } from '../features/farm-context/api';
import vi from '../locales/vi.json';
import { AppShell, type NavItem } from '../shared/components/AppShell';
import { StateNotice } from '../shared/components/StateNotice';
import { ApiError } from '../shared/api/http';
import { formatDateTime } from '../shared/utils/format';

type AuthedNavId = 'overview' | 'risk' | 'observations';

const NAV_ITEMS: NavItem[] = [
  { id: 'overview', label: vi.nav.overview, group: 'groupTrack', icon: 'overview' },
  { id: 'risk', label: vi.nav.risk, group: 'groupTrack', icon: 'risk' },
  { id: 'observations', label: vi.nav.observations, group: 'groupTrack', icon: 'data' },
  { id: 'proposals', label: vi.nav.proposals, group: 'groupWork', icon: 'proposals', disabled: true },
  { id: 'plans', label: vi.nav.plans, group: 'groupWork', icon: 'plans', disabled: true },
  { id: 'inventory', label: vi.nav.inventory, group: 'groupWork', icon: 'inventory', disabled: true },
  { id: 'scenarios', label: vi.nav.scenarios, group: 'groupAnalysis', icon: 'scenarios', disabled: true },
  { id: 'history', label: vi.nav.history, group: 'groupAnalysis', icon: 'history', disabled: true },
  { id: 'stats', label: vi.nav.stats, group: 'groupAnalysis', icon: 'stats', disabled: true },
  { id: 'logs', label: vi.nav.logs, group: 'groupAnalysis', icon: 'logs', disabled: true },
  { id: 'settings', label: vi.nav.settings, group: 'other', icon: 'settings', disabled: true },
  { id: 'account', label: vi.nav.account, group: 'other', icon: 'account', disabled: true },
];

const NAV_PATHS: Record<AuthedNavId, string> = {
  overview: '/overview',
  risk: '/risk',
  observations: '/observations',
};

function navFromPath(pathname: string): AuthedNavId {
  if (pathname === '/risk') return 'risk';
  if (pathname === '/observations') return 'observations';
  return 'overview';
}

export function App() {
  const queryClient = useQueryClient();
  const [session, setSession] = useState<ManagerSession | null>(null);
  const [authReady, setAuthReady] = useState(false);
  const [pathname, setPathname] = useState(() => window.location.pathname);
  const [authRestoreError, setAuthRestoreError] = useState('');
  const [farms, setFarms] = useState<Farm[]>([]);
  const [selectedFarmId, setSelectedFarmId] = useState('');
  const [signOutPending, setSignOutPending] = useState(false);
  const [signOutError, setSignOutError] = useState('');

  const navigate = useCallback((nextPath: string, replace = false) => {
    if (window.location.pathname !== nextPath) {
      if (replace) {
        window.history.replaceState(null, '', nextPath);
      } else {
        window.history.pushState(null, '', nextPath);
      }
    }
    setPathname(nextPath);
  }, []);

  useEffect(() => {
    const onPopState = () => setPathname(window.location.pathname);
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

  useEffect(() => {
    let active = true;
    void restoreManagerSession().then((restored) => {
      if (active) {
        setSession(restored);
        setAuthRestoreError('');
      }
    }).catch(() => {
      if (active) {
        setSession(null);
        setAuthRestoreError(vi.login.serviceUnavailable);
        navigate('/login', true);
      }
    }).finally(() => {
      if (active) setAuthReady(true);
    });
    const onExpired = () => {
      queryClient.clear();
      setSession(null);
      setAuthRestoreError('');
      setSignOutError('');
      navigate('/login', true);
    };
    window.addEventListener('vifarm:session-expired', onExpired);
    return () => {
      active = false;
      window.removeEventListener('vifarm:session-expired', onExpired);
    };
  }, [navigate, queryClient]);

  useEffect(() => {
    if (session && pathname === '/login') {
      navigate('/overview', true);
    }
  }, [session, pathname, navigate]);

  useEffect(() => {
    if (!session) {
      setFarms([]);
      setSelectedFarmId('');
      return;
    }
    let active = true;
    fetchFarms(session.csrfToken)
      .then((list) => {
        if (!active) return;
        setFarms(list);
        setSelectedFarmId((prev) =>
          prev && list.some((f) => f.id === prev) ? prev : (list[0]?.id ?? '')
        );
      })
      .catch(() => {
        if (active) setFarms([]);
      });
    return () => {
      active = false;
    };
  }, [session]);

  if (!authReady) return <StateNotice kind="loading" message={vi.common.loading} />;

  if (pathname === '/') {
    return <LandingPage signedIn={session !== null}
      onSignIn={() => navigate(session ? '/overview' : '/login')} />;
  }

  if (!session) {
    return pathname === '/login' ? (
      <LoginPage
        onSuccess={(newSession) => {
          setAuthRestoreError('');
          setSignOutError('');
          setSession(newSession);
          navigate('/overview');
        }}
        onBack={() => navigate('/')}
        initialError={authRestoreError}
      />
    ) : (
      <LandingPage onSignIn={() => navigate('/login')} />
    );
  }

  const activeNavId = navFromPath(pathname);
  const selectedFarm = farms.find((f) => f.id === selectedFarmId) ?? null;
  const timezone = selectedFarm?.timezone ?? 'Asia/Ho_Chi_Minh';

  const breadcrumbLabel =
    activeNavId === 'overview'
      ? vi.nav.overview
      : activeNavId === 'risk'
        ? vi.nav.risk
        : vi.nav.observations;

  const pageTitle =
    activeNavId === 'overview'
      ? vi.nav.overview
      : activeNavId === 'risk'
        ? vi.nav.riskPageTitle
        : vi.nav.observations;

  return (
    <AppShell
      navItems={NAV_ITEMS}
      activeNavId={activeNavId}
      onSelectNav={(id) => {
        if (id === 'overview' || id === 'risk' || id === 'observations') {
          navigate(NAV_PATHS[id]);
        }
      }}
      breadcrumbLabel={breadcrumbLabel}
      pageTitle={pageTitle}
      pageHeaderRight={
        activeNavId === 'overview' ? formatDateTime(new Date().toISOString(), timezone) : undefined
      }
      farms={farms}
      selectedFarmId={selectedFarmId}
      onSelectFarm={setSelectedFarmId}
      managerName={session.profile.fullName || vi.nav.defaultManager}
      signOutLabel={vi.login.signOut}
      onSignOut={() => {
        if (signOutPending) return;
        setSignOutPending(true);
        setSignOutError('');
        void signOutManager(session.csrfToken).then(() => {
          queryClient.clear();
          setSession(null);
          navigate('/');
        }).catch((cause) => {
          if (cause instanceof ApiError && cause.status === 401) return;
          setSignOutError(vi.login.signOutFailed);
        }).finally(() => setSignOutPending(false));
      }}
    >
      {signOutError && <StateNotice kind="error" message={signOutError} />}
      {activeNavId === 'overview' ? (
        <OverviewPage
          csrfToken={session.csrfToken}
          farmId={selectedFarmId}
          timezone={timezone}
          onNavigate={(target) => navigate(NAV_PATHS[target])}
        />
      ) : activeNavId === 'risk' ? (
        <RiskPage
          csrfToken={session.csrfToken}
          farmId={selectedFarmId}
          timezone={timezone}
        />
      ) : (
        <MonitoringPage
          csrfToken={session.csrfToken}
          farmId={selectedFarmId}
          timezone={timezone}
        />
      )}
    </AppShell>
  );
}
