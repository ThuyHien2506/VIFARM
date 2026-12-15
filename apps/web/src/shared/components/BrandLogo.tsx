type BrandLogoProps = {
  onClick?: () => void;
};

export function BrandLogo({ onClick }: BrandLogoProps) {
  const content = (
    <span className="vf-brand">
      <img className="vf-brand-logo" src="/vifarm-logo.png" alt="ViFarm" />
    </span>
  );

  if (!onClick) {
    return content;
  }

  return (
    <button className="vf-brand-button" type="button" onClick={onClick}>
      {content}
    </button>
  );
}
