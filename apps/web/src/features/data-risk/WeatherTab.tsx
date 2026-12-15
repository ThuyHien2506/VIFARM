import { Button } from '../../shared/components/Button';
import { SelectField } from '../../shared/components/SelectField';
import { StateNotice } from '../../shared/components/StateNotice';
import { StatusBadge } from '../../shared/components/StatusBadge';
import { formatDateTime, formatMetricName } from '../../shared/utils/format';
import type { WeatherForecast } from './api';
import vi from '../../locales/vi.json';

type WeatherTabProps = {
  forecasts: WeatherForecast[];
  metricFilter: string;
  timezone: string;
  hasZone: boolean;
  syncing: boolean;
  onMetricFilterChange: (metric: string) => void;
  onSyncWeather: () => void;
};

export function WeatherTab({
  forecasts,
  metricFilter,
  timezone,
  hasZone,
  syncing,
  onMetricFilterChange,
  onSyncWeather,
}: WeatherTabProps) {
  const latestIssuedAt = forecasts[0]?.issuedAt ?? null;

  return (
    <div className="vf-stack">
      <div className="vf-section-bar">
        <div>
          <h2>{vi.dataRisk.weatherTitle}</h2>
          <p className="vf-muted">
            {vi.dataRisk.weatherSubtitle}
            {latestIssuedAt
              ? ` ${vi.common.separator} ${vi.dataRisk.issuedAt}: ${formatDateTime(latestIssuedAt, timezone)}`
              : ''}
          </p>
        </div>
        <Button disabled={!hasZone || syncing} onClick={onSyncWeather}>
          {syncing ? vi.dataRisk.syncingWeather : vi.dataRisk.syncWeather}
        </Button>
      </div>

      <section className="vf-card vf-table-card">
        <div className="vf-section-bar">
          <h3>{vi.dataRisk.forecastListTitle}</h3>
          <div className="vf-inline-filter">
            <SelectField
              id="weather-metric-filter"
              label={vi.dataRisk.metricFilter}
              value={metricFilter}
              onChange={(e) => onMetricFilterChange(e.target.value)}
              options={[
                { value: '', label: vi.common.all },
                { value: 'air_temperature', label: formatMetricName('air_temperature') },
                { value: 'relative_humidity', label: formatMetricName('relative_humidity') },
                { value: 'precipitation', label: formatMetricName('precipitation') },
                { value: 'wind_speed', label: formatMetricName('wind_speed') },
              ]}
            />
          </div>
        </div>

        {forecasts.length === 0 ? (
          <StateNotice kind="empty" message={vi.dataRisk.noForecasts} />
        ) : (
          <div className="vf-table-wrap">
            <table className="vf-table">
              <thead>
                <tr>
                  <th>{vi.dataRisk.validAt}</th>
                  <th>{vi.dataRisk.issuedAt}</th>
                  <th>{vi.dataRisk.metricCol}</th>
                  <th>{vi.dataRisk.valueCol}</th>
                  <th>{vi.dataRisk.statusCol}</th>
                </tr>
              </thead>
              <tbody>
                {forecasts.slice(0, 72).map((item) => (
                  <tr key={item.id}>
                    <td>{formatDateTime(item.validAt, timezone)}</td>
                    <td>{formatDateTime(item.issuedAt, timezone)}</td>
                    <td>{formatMetricName(item.metric)}</td>
                    <td>
                      {item.value} {item.unit}
                    </td>
                    <td>
                      <StatusBadge
                        label={item.qualityStatus}
                        tone={item.qualityStatus === 'VALID' ? 'info' : 'warning'}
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
