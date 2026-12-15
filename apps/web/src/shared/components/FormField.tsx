import type { InputHTMLAttributes } from 'react';

type FormFieldProps = InputHTMLAttributes<HTMLInputElement> & {
  id: string;
  label: string;
};

export function FormField({ id, label, className = '', ...props }: FormFieldProps) {
  return (
    <div className="vf-field">
      <label className="vf-field-label" htmlFor={id}>
        {label}
      </label>
      <input id={id} className={`vf-input ${className}`.trim()} {...props} />
    </div>
  );
}
