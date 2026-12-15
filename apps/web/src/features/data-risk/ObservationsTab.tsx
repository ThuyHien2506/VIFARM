import { SelectField } from '../../shared/components/SelectField';
import { StateNotice } from '../../shared/components/StateNotice';
import { StatusBadge } from '../../shared/components/StatusBadge';
import { formatDateTime, formatMetricName } from '../../shared/utils/format';
import type { Observation, SourceStatus } from './api';
import vi from '../../locales/vi.json';

type ObservationsTabProps = {
  sources: SourceStatus[];
  observations: Observation[];
  metricFilter: string;
  timezone: string;
  onMetricFilterChange: (metric: string) => void;
};

const SUMMARY_METRICS = ['air_temperature', 'relative_humidity', 'soil_moisture'];

export function ObservationsTab({
  sources,
  observations,
  metricFilter,
  timezone,
  onMetricFilterChange,
}: ObservationsTabProps) {
  const latestByMetric = new Map<string, Observation>();
  for (const item of observations) {
    if (!latestByMetric.has(item.metric)) {
      latestByMetric.set(item.metric, item);
    }
  }

  return (
    <div className="vf-stack">
      <section className="vf-card vf-table-card">
        <div className="vf-section-bar">
          <div>
            <h2>{vi.dataRisk.sourcesTitle}</h2>
            <p className="vf-muted">{vi.dataRisk.sourcesSubtitle}</p>
          </div>
        </div>
        {sources.length === 0 ? (
          <StateNotice kind="empty" message={vi.dataRisk.noSources} />
        ) : (
          <div className="vf-source-grid">
            {sources.map((src) => (
              <div key={src.sourceId} className="vf-source-item">
                <div className="vf-source-head">
                  <strong>{src.name}</strong>
                  <StatusBadge
                    label={src.status}
                    tone={src.status === 'ACTIVE' ? 'success' : 'neutral'}
                  />
                </div>
                <p className="vf-muted">
                  {vi.dataRisk.sourceValid24h}: <strong>{src.validCount24h}</strong> {vi.common.separator}{' '}
                  {vi.dataRisk.sourceRejected24h}: <strong>{src.rejectedCount24h}</strong>
                </p>
                <p className="vf-muted">
                  {vi.dataRisk.lastObserved}: {formatDateTime(src.lastObservedAt, timezone)}
                </p>
                {src.lastRejectReason && (
                  <p className="vf-error-inline">
                    {vi.dataRisk.lastError}: {src.lastRejectReason}
                  </p>
                )}
              </div>
            ))}
          </div>
        )}
      </section>

      <div className="vf-kpi-grid vf-kpi-grid--3">
        {SUMMARY_METRICS.map((metricKey) => {
          const latest = latestByMetric.get(metricKey);
          return (
            <div key={metricKey} className="vf-card vf-kpi-card">
              <span className="vf-kpi-label">{formatMetricName(metricKey)}</span>
              <strong className="vf-kpi-value">
                {latest ? `${latest.value} ${latest.unit}` : vi.common.noData}
              </strong>
              <span className="vf-kpi-sub">
                {latest ? formatDateTime(latest.observedAt, timezone) : vi.dataRisk.missingMetricNote}
              </span>
            </div>
          );
        })}
      </div>

      <section className="vf-card vf-table-card">
        <div className="vf-section-bar">
          <h3>{vi.dataRisk.observationsTitle}</h3>
          <div className="vf-inline-filter">
            <SelectField
              id="obs-metric-filter"
              label={vi.dataRisk.metricFilter}
              value={metricFilter}
              onChange={(e) => onMetricFilterChange(e.target.value)}
              options={[
                { value: '', label: vi.common.all },
                { value: 'air_temperature', label: formatMetricName('air_temperature') },
                { value: 'relative_humidity', label: formatMetricName('relative_humidity') },
                { value: 'soil_moisture', label: formatMetricName('soil_moisture') },
              ]}
            />
          </div>
        </div>
        {observations.length === 0 ? (
          <StateNotice kind="empty" message={vi.dataRisk.noObservations} />
        ) : (
          <div className="vf-table-wrap">
            <table className="vf-table">
              <thead>
                <tr>
                  <th>{vi.dataRisk.observedAt}</th>
                  <th>{vi.dataRisk.receivedAt}</th>
                  <th>{vi.dataRisk.metricCol}</th>
                  <th>{vi.dataRisk.valueCol}</th>
                  <th>{vi.dataRisk.statusCol}</th>
                </tr>
              </thead>
              <tbody>
                {observations.slice(0, 50).map((obs) => (
                  <tr key={obs.id}>
                    <td>{formatDateTime(obs.observedAt, timezone)}</td>
                    <td>{formatDateTime(obs.receivedAt, timezone)}</td>
                    <td>{formatMetricName(obs.metric)}</td>
                    <td>
                      {obs.value} {obs.unit}
                    </td>
                    <td>
                      <StatusBadge
                        label={obs.qualityStatus}
                        tone={obs.qualityStatus === 'VALID' ? 'success' : 'warning'}
                      />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
