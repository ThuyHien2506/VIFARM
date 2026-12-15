import type { SelectHTMLAttributes } from 'react';

type SelectOption = {
  value: string;
  label: string;
};

type SelectFieldProps = SelectHTMLAttributes<HTMLSelectElement> & {
  id: string;
  label: string;
  options: SelectOption[];
  placeholder?: string;
};

export function SelectField({
  id,
  label,
  options,
  placeholder,
  className = '',
  ...props
}: SelectFieldProps) {
  return (
    <div className="vf-field">
      <label className="vf-field-label" htmlFor={id}>
        {label}
      </label>
      <select id={id} className={`vf-input vf-select ${className}`.trim()} {...props}>
        {placeholder && <option value="">{placeholder}</option>}
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
    </div>
  );
}
