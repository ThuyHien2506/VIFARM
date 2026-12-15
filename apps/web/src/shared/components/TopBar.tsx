import type { ReactNode } from 'react';
import { BrandLogo } from './BrandLogo';

type TopBarProps = {
  onBrandClick?: () => void;
  actions?: ReactNode;
};

export function TopBar({ onBrandClick, actions }: TopBarProps) {
  return (
    <header className="vf-topbar">
      <BrandLogo onClick={onBrandClick} />
      {actions && <div className="vf-topbar-actions">{actions}</div>}
    </header>
  );
}
