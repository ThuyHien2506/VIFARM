import { useState, type ReactNode } from 'react';
import type { Farm } from '../../features/farm-context/api';
import vi from '../../locales/vi.json';
import { BrandLogo } from './BrandLogo';

export type NavGroupKey = 'groupTrack' | 'groupWork' | 'groupAnalysis' | 'other';

export type NavIconId =
  | 'overview'
  | 'risk'
  | 'data'
  | 'proposals'
  | 'plans'
  | 'inventory'
  | 'scenarios'
  | 'history'
  | 'stats'
  | 'logs'
  | 'settings'
  | 'account';

export type NavItem = {
  id: string;
  label: string;
  group: NavGroupKey;
  icon: NavIconId;
  disabled?: boolean;
};

type AppShellProps = {
  navItems: NavItem[];
  activeNavId: string;
  onSelectNav: (id: string) => void;
  breadcrumbLabel: string;
  pageTitle: string;
  pageHeaderRight?: ReactNode;
  farms: Farm[];
  selectedFarmId: string;
  onSelectFarm: (farmId: string) => void;
  managerName: string;
  signOutLabel: string;
  onSignOut: () => void;
  children: ReactNode;
};

function NavIcon({ icon }: { icon: NavIconId }) {
  const common = {
    width: 18,
    height: 18,
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 1.8,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
    'aria-hidden': true,
  };

  switch (icon) {
    case 'overview':
      return (
        <svg {...common}>
          <title>overview</title>
          <rect x="3" y="3" width="7" height="9" rx="1" />
          <rect x="14" y="3" width="7" height="5" rx="1" />
          <rect x="14" y="12" width="7" height="9" rx="1" />
          <rect x="3" y="16" width="7" height="5" rx="1" />
        </svg>
      );
    case 'risk':
      return (
        <svg {...common}>
          <title>risk</title>
          <path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3Z" />
          <path d="M12 9v4" />
          <path d="M12 17h.01" />
        </svg>
      );
    case 'data':
      return (
        <svg {...common}>
          <title>data</title>
          <ellipse cx="12" cy="5" rx="9" ry="3" />
          <path d="M3 5v14a9 3 0 0 0 18 0V5" />
          <path d="M3 12a9 3 0 0 0 18 0" />
        </svg>
      );
    case 'proposals':
      return (
        <svg {...common}>
          <title>proposals</title>
          <path d="M15 14c.2-1 .7-1.7 1.5-2.5 1-.9 1.5-2.2 1.5-3.5A6 6 0 0 0 6 8c0 1 .2 2.2 1.5 3.5.7.7 1.3 1.5 1.5 2.5" />
          <path d="M9 18h6" />
          <path d="M10 22h4" />
        </svg>
      );
    case 'plans':
      return (
        <svg {...common}>
          <title>plans</title>
          <rect x="3" y="4" width="18" height="18" rx="2" />
          <path d="M16 2v4" />
          <path d="M8 2v4" />
          <path d="M3 10h18" />
        </svg>
      );
    case 'inventory':
      return (
        <svg {...common}>
          <title>inventory</title>
          <path d="m7.5 4.27 9 5.15" />
          <path d="M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16Z" />
          <path d="m3.3 7 8.7 5 8.7-5" />
          <path d="M12 22V12" />
        </svg>
      );
    case 'scenarios':
      return (
        <svg {...common}>
          <title>scenarios</title>
          <line x1="6" x2="6" y1="3" y2="15" />
          <circle cx="18" cy="6" r="3" />
          <circle cx="6" cy="18" r="3" />
          <path d="M18 9a9 9 0 0 1-9 9" />
        </svg>
      );
    case 'history':
      return (
        <svg {...common}>
          <title>history</title>
          <path d="m3 17 2 2 4-4" />
          <path d="m3 7 2 2 4-4" />
          <path d="M13 6h8" />
          <path d="M13 12h8" />
          <path d="M13 18h8" />
        </svg>
      );
    case 'stats':
      return (
        <svg {...common}>
          <title>stats</title>
          <path d="M3 3v18h18" />
          <path d="m19 9-5 5-4-4-3 3" />
        </svg>
      );
    case 'logs':
      return (
        <svg {...common}>
          <title>logs</title>
          <path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8" />
          <path d="M3 3v5h5" />
          <path d="M12 7v5l4 2" />
        </svg>
      );
    case 'settings':
      return (
        <svg {...common}>
          <title>settings</title>
          <line x1="21" x2="14" y1="4" y2="4" />
          <line x1="10" x2="3" y1="4" y2="4" />
          <line x1="21" x2="12" y1="12" y2="12" />
          <line x1="8" x2="3" y1="12" y2="12" />
          <line x1="21" x2="16" y1="20" y2="20" />
          <line x1="12" x2="3" y1="20" y2="20" />
          <line x1="14" x2="14" y1="2" y2="6" />
          <line x1="8" x2="8" y1="10" y2="14" />
          <line x1="16" x2="16" y1="18" y2="22" />
        </svg>
      );
    case 'account':
      return (
        <svg {...common}>
          <title>account</title>
          <circle cx="12" cy="12" r="10" />
          <circle cx="12" cy="10" r="3" />
          <path d="M7 20.662V19a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v1.662" />
        </svg>
      );
  }
}

const GROUPS: Array<{ key: NavGroupKey; label: string }> = [
  { key: 'groupTrack', label: vi.nav.groupTrack },
  { key: 'groupWork', label: vi.nav.groupWork },
  { key: 'groupAnalysis', label: vi.nav.groupAnalysis },
];

export function AppShell({
  navItems,
  activeNavId,
  onSelectNav,
  breadcrumbLabel,
  pageTitle,
  pageHeaderRight,
  farms,
  selectedFarmId,
  onSelectFarm,
  managerName,
  signOutLabel,
  onSignOut,
  children,
}: AppShellProps) {
  const [sidebarOpen, setSidebarOpen] = useState(true);
  const bottomItems = navItems.filter((item) => item.group === 'other');

  return (
    <div className="vf-shell">
      {sidebarOpen && (
        <aside className="vf-sidebar">
          <div className="vf-sidebar-brand">
            <BrandLogo />
          </div>

          <nav className="vf-nav" aria-label={vi.nav.ariaLabel}>
            {GROUPS.map((group) => {
              const items = navItems.filter((item) => item.group === group.key);
              if (items.length === 0) return null;
              return (
                <div key={group.key} className="vf-nav-group">
                  <div className="vf-nav-group-label">{group.label}</div>
                  {items.map((item) => (
                    <button
                      key={item.id}
                      type="button"
                      disabled={item.disabled}
                      className={`vf-nav-item ${item.id === activeNavId ? 'is-active' : ''}`}
                      onClick={() => onSelectNav(item.id)}
                    >
                      <span className="vf-nav-item-left">
                        <NavIcon icon={item.icon} />
                        <span>{item.label}</span>
                      </span>
                    </button>
                  ))}
                </div>
              );
            })}

            {bottomItems.length > 0 && (
              <div className="vf-nav-group vf-nav-group--bottom">
                {bottomItems.map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    disabled={item.disabled}
                    className={`vf-nav-item ${item.id === activeNavId ? 'is-active' : ''}`}
                    onClick={() => onSelectNav(item.id)}
                  >
                    <span className="vf-nav-item-left">
                      <NavIcon icon={item.icon} />
                      <span>{item.label}</span>
                    </span>
                  </button>
                ))}
              </div>
            )}
          </nav>
        </aside>
      )}

      <div className="vf-shell-main">
        <header className="vf-global-header">
          <div className="vf-global-header-left">
            <button
              type="button"
              className="vf-icon-btn"
              aria-label={vi.nav.toggleSidebar}
              onClick={() => setSidebarOpen((prev) => !prev)}
            >
              <svg
                width="20"
                height="20"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.8"
                strokeLinecap="round"
                strokeLinejoin="round"
              >
                <title>sidebar</title>
                <rect width="18" height="18" x="3" y="3" rx="2" />
                <path d="M9 3v18" />
              </svg>
            </button>
            <span className="vf-breadcrumb-current">{breadcrumbLabel}</span>
          </div>

          <div className="vf-global-header-right">
            {farms.length > 0 && (
              <label className="vf-farm-pill">
                <svg
                  width="18"
                  height="18"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="1.8"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                >
                  <title>farm</title>
                  <path d="M7 20h10" />
                  <path d="M10 20c5.5-2.5.8-6.4 3-10" />
                  <path d="M9.5 9.4c1.1.8 1.8 2.2 2.3 3.7-2 .4-3.5.4-4.8-.3-1.2-.6-2.3-1.9-3-4.2 2.8-.5 4.4 0 5.5.8z" />
                  <path d="M14.1 6a7 7 0 0 0-1.1 4c1.9-.1 3.3-.6 4.3-1.4 1-1 1.6-2.3 1.7-4.6-2.7.1-4 1-4.9 2z" />
                </svg>
                <select
                  aria-label={vi.nav.selectFarm}
                  className="vf-farm-select"
                  value={selectedFarmId}
                  onChange={(e) => onSelectFarm(e.target.value)}
                >
                  {farms.map((farm) => (
                    <option key={farm.id} value={farm.id}>
                      {farm.name}
                    </option>
                  ))}
                </select>
              </label>
            )}

            <div className="vf-account-pill">
              <span className="vf-avatar-circle" aria-hidden="true">
                <svg
                  width="18"
                  height="18"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="1.8"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                >
                  <title>user</title>
                  <circle cx="12" cy="8" r="5" />
                  <path d="M20 21a8 8 0 0 0-16 0" />
                </svg>
              </span>
              <span className="vf-account-name">{managerName}</span>
            </div>

            <button type="button" className="vf-signout-link" onClick={onSignOut}>
              {signOutLabel}
            </button>
          </div>
        </header>

        <div className="vf-page-header">
          <h1>{pageTitle}</h1>
          {pageHeaderRight && <div className="vf-page-header-right">{pageHeaderRight}</div>}
        </div>

        <main className="vf-shell-content">{children}</main>
      </div>
    </div>
  );
}
