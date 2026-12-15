type StateNoticeProps = {
  kind: 'loading' | 'empty' | 'error';
  message: string;
};

export function StateNotice({ kind, message }: StateNoticeProps) {
  return (
    <div className={`vf-notice vf-notice--${kind}`} role={kind === 'error' ? 'alert' : 'status'}>
      {message}
    </div>
  );
}
