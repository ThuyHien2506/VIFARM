import vi from '../../locales/vi.json';

export function formatDateTime(iso: string | null | undefined, timeZone = 'Asia/Ho_Chi_Minh'): string {
  if (!iso) {
    return vi.common.noData;
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone,
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

export function formatMetricName(metric: string): string {
  const labels = vi.metrics as Record<string, string>;
  return labels[metric] ?? metric;
}

export function formatStageName(stage: string): string {
  const labels = vi.stages as Record<string, string>;
  return labels[stage] ?? stage;
}

export function formatRiskLevel(level: string | null | undefined): string {
  if (!level) {
    return vi.common.noData;
  }
  const labels = vi.riskLevels as Record<string, string>;
  return labels[level] ?? level;
}

export function formatMissingReason(reason: string): string {
  if (reason.startsWith('MISSING_VWC_')) return `${vi.missingReasons.MISSING_VWC_PREFIX} ${reason.slice(12)} m.`;
  if (reason.startsWith('VWC_OUTSIDE_MODEL_RANGE_')) return `${vi.missingReasons.VWC_OUTSIDE_MODEL_RANGE_PREFIX} ${reason.slice(24)} m.`;
  const labels = vi.missingReasons as Record<string, string>;
  return labels[reason] ?? reason;
}

export function formatScore(value: number | null | undefined): string {
  if (value === null || value === undefined) {
    return vi.common.emDash;
  }
  return value.toFixed(2).replace('.', ',');
}

export function formatCommaNumber(value: number | null | undefined, decimals = 1): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return vi.common.emDash;
  }
  return value.toFixed(decimals).replace('.', ',');
}

export function formatTimeOnly(iso: string | null | undefined, timeZone = 'Asia/Ho_Chi_Minh'): string {
  if (!iso) return vi.common.emDash;
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return vi.common.emDash;
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone,
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

export function formatShortDate(dateOrIso: string, timeZone = 'Asia/Ho_Chi_Minh'): string {
  if (/^\d{4}-\d{2}-\d{2}$/.test(dateOrIso)) {
    const [, m, d] = dateOrIso.split('-');
    return `${d}/${m}`;
  }
  const date = new Date(dateOrIso);
  if (Number.isNaN(date.getTime())) return dateOrIso;
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone,
    day: '2-digit',
    month: '2-digit',
  }).format(date);
}

export function formatShortDateTime(iso: string | null | undefined, timeZone = 'Asia/Ho_Chi_Minh'): string {
  if (!iso) return vi.common.emDash;
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  const time = formatTimeOnly(iso, timeZone);
  const day = formatShortDate(iso, timeZone);
  return `${time} ${day}`;
}

export function formatHazardType(hazardType: string): string {
  const labels = vi.hazards as Record<string, string>;
  return labels[hazardType] ?? hazardType;
}

export function formatEvidenceSource(sourceKey: string): string {
  const labels = vi.evidenceSources as Record<string, string>;
  return labels[sourceKey] ?? sourceKey;
}

export function formatImageEvidenceLevel(level: unknown): string {
  if (typeof level !== 'string') return vi.common.noData;
  const labels: Record<string, string> = {
    CLEAR: 'Rõ',
    SUSPECT: 'Nghi ngờ',
    NONE: 'Không có dấu hiệu',
  };
  return labels[level] ?? level;
}

export function formatAiClass(aiClass: string | null | undefined): string {
  if (!aiClass) return vi.common.emDash;
  const labels = vi.aiClasses as Record<string, string>;
  return labels[aiClass] ?? aiClass;
}
