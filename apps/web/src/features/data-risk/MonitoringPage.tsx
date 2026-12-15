import { useCallback, useEffect, useMemo, useState } from 'react';
import vi from '../../locales/vi.json';
import { Button } from '../../shared/components/Button';
import { SelectField } from '../../shared/components/SelectField';
import { StateNotice } from '../../shared/components/StateNotice';
import { StatusBadge } from '../../shared/components/StatusBadge';
import {
  formatAiClass,
  formatCommaNumber,
  formatDateTime,
  formatMetricName,
  formatShortDate,
  formatTimeOnly,
} from '../../shared/utils/format';
import { type Zone, fetchZones } from '../farm-context/api';
import {
  type LeafImageObservation,
  type Observation,
  type SourceStatus,
  type WeatherForecast,
  fetchLeafImages,
  fetchObservations,
  fetchSourcesStatus,
  fetchWeather,
  syncWeather,
} from './api';

type MonitoringPageProps = {
  authorization: string;
  farmId: string;
  timezone: string;
};

type MonitoringTabId = 'field' | 'forecast' | 'visual';
type TimeWindow = '24h' | '7d' | '30d';

function computeRange(windowKey: TimeWindow): { from: string; to: string } {
  const now = new Date();
  const hours = windowKey === '24h' ? 24 : windowKey === '7d' ? 24 * 7 : 24 * 30;
  const from = new Date(now.getTime() - hours * 3600_000);
  return { from: from.toISOString(), to: now.toISOString() };
}

function Sparkline({
  values,
  stroke = '#246b45',
}: {
  values: number[];
  stroke?: string;
}) {
  const width = 170;
  const height = 32;
  if (values.length < 2) {
    return (
      <svg className="vf-sparkline" viewBox={`0 0 ${width} ${height}`} aria-hidden="true">
        <line
          x1="2"
          y1={height / 2}
          x2={width - 2}
          y2={height / 2}
          stroke="#dde5de"
          strokeWidth="1.5"
          strokeDasharray="3 3"
        />
      </svg>
    );
  }
  const min = Math.min(...values);
  const max = Math.max(...values);
  const span = max - min || 1;
  const points = values
    .map((v, idx) => {
      const x = 2 + (idx / (values.length - 1)) * (width - 4);
      const y = height - 4 - ((v - min) / span) * (height - 8);
      return `${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .join(' ');
  return (
    <svg className="vf-sparkline" viewBox={`0 0 ${width} ${height}`} aria-hidden="true">
      <polyline
        fill="none"
        stroke={stroke}
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
        points={points}
      />
    </svg>
  );
}

function SoilMoistureChart({
  series20,
  series40,
  timezone,
}: {
  series20: Observation[];
  series40: Observation[];
  timezone: string;
}) {
  const width = 660;
  const height = 220;
  const padL = 44;
  const padR = 12;
  const padT = 8;
  const padB = 26;
  const plotW = width - padL - padR;
  const plotH = height - padT - padB;
  const yMin = 0.06;
  const yMax = 0.18;

  const yPos = (val: number) => {
    const clamped = Math.max(yMin, Math.min(yMax, val));
    return padT + plotH - ((clamped - yMin) / (yMax - yMin)) * plotH;
  };

  const toPoints = (list: Observation[]) => {
    if (list.length === 0) return [];
    const sorted = [...list].sort(
      (a, b) => new Date(a.observedAt).getTime() - new Date(b.observedAt).getTime()
    );
    const step = sorted.length > 1 ? plotW / (sorted.length - 1) : 0;
    return sorted.map((item, idx) => ({
      x: padL + (sorted.length > 1 ? idx * step : plotW / 2),
      y: yPos(item.value),
      label: formatShortDate(item.observedAt, timezone),
    }));
  };

  const pts20 = toPoints(series20);
  const pts40 = toPoints(series40);
  const ticksY = [0.06, 0.09, 0.12, 0.15, 0.18];
  const fcY = yPos(0.15);
  const irrY = yPos(0.118);

  const labelSource = pts20.length >= pts40.length ? pts20 : pts40;
  const labelIndices =
    labelSource.length <= 7
      ? labelSource.map((_, i) => i)
      : [0, Math.floor(labelSource.length / 2), labelSource.length - 1];

  return (
    <svg
      className="vf-chart-svg"
      viewBox={`0 0 ${width} ${height}`}
      role="img"
      aria-label={vi.monitoring.soilChartAria}
    >
      <rect
        x={padL}
        y={fcY}
        width={plotW}
        height={Math.max(0, irrY - fcY)}
        fill="#e7f0e8"
        opacity="0.65"
      />
      {ticksY.map((t) => {
        const y = yPos(t);
        return (
          <g key={t}>
            <line x1={padL} y1={y} x2={padL + plotW} y2={y} stroke="#eaecf0" strokeWidth="1" />
            <text x={padL - 8} y={y + 4} textAnchor="end" className="vf-chart-axis-text">
              {formatCommaNumber(t, 2)}
            </text>
          </g>
        );
      })}
      <line
        x1={padL}
        y1={fcY}
        x2={padL + plotW}
        y2={fcY}
        stroke="#246b45"
        strokeWidth="1.5"
        strokeDasharray="4 4"
      />
      <line
        x1={padL}
        y1={irrY}
        x2={padL + plotW}
        y2={irrY}
        stroke="#b42318"
        strokeWidth="1.5"
        strokeDasharray="4 4"
      />
      {pts40.length > 1 && (
        <polyline
          fill="none"
          stroke="#2563eb"
          strokeWidth="2"
          points={pts40.map((p) => `${p.x},${p.y}`).join(' ')}
        />
      )}
      {pts40.map((p, idx) => (
        <circle key={`40-${p.x}-${idx}`} cx={p.x} cy={p.y} r="3" fill="#2563eb" />
      ))}
      {pts20.length > 1 && (
        <polyline
          fill="none"
          stroke="#246b45"
          strokeWidth="2"
          points={pts20.map((p) => `${p.x},${p.y}`).join(' ')}
        />
      )}
      {pts20.map((p, idx) => (
        <circle key={`20-${p.x}-${idx}`} cx={p.x} cy={p.y} r="3" fill="#246b45" />
      ))}
      {labelIndices.map((idx) => {
        const p = labelSource[idx];
        if (!p) return null;
        return (
          <text
            key={`x-${p.x}-${idx}`}
            x={p.x}
            y={height - 6}
            textAnchor="middle"
            className="vf-chart-axis-text"
          >
            {p.label}
          </text>
        );
      })}
    </svg>
  );
}

function WeatherComboChart({
  temps,
  hums,
  rains,
  timezone,
}: {
  temps: Observation[];
  hums: Observation[];
  rains: Observation[];
  timezone: string;
}) {
  const width = 1046;
  const height = 200;
  const padL = 44;
  const padR = 48;
  const padT = 8;
  const padB = 26;
  const plotW = width - padL - padR;
  const plotH = height - padT - padB;

  const yTemp = (v: number) => {
    const clamped = Math.max(10, Math.min(35, v));
    return padT + plotH - ((clamped - 10) / 25) * plotH;
  };
  const yHum = (v: number) => {
    const clamped = Math.max(40, Math.min(100, v));
    return padT + plotH - ((clamped - 40) / 60) * plotH;
  };

  const sortAsc = (list: Observation[]) =>
    [...list].sort((a, b) => new Date(a.observedAt).getTime() - new Date(b.observedAt).getTime());

  const tAsc = sortAsc(temps);
  const hAsc = sortAsc(hums);
  const rAsc = sortAsc(rains);

  const mapPoints = (list: Observation[], yFn: (v: number) => number) => {
    const step = list.length > 1 ? plotW / (list.length - 1) : 0;
    return list.map((item, idx) => ({
      x: padL + (list.length > 1 ? idx * step : plotW / 2),
      y: yFn(item.value),
      label: formatShortDate(item.observedAt, timezone),
    }));
  };

  const tPts = mapPoints(tAsc, yTemp);
  const hPts = mapPoints(hAsc, yHum);
  const rMax = Math.max(10, ...rAsc.map((r) => r.value));
  const labelSource = tPts.length >= hPts.length ? tPts : hPts;
  const labelIndices =
    labelSource.length <= 7
      ? labelSource.map((_, i) => i)
      : [
          0,
          Math.floor(labelSource.length / 3),
          Math.floor((2 * labelSource.length) / 3),
          labelSource.length - 1,
        ];

  return (
    <svg
      className="vf-chart-svg"
      viewBox={`0 0 ${width} ${height}`}
      role="img"
      aria-label={vi.monitoring.weatherChartAria}
    >
      {[10, 15, 20, 25, 30, 35].map((t) => {
        const y = yTemp(t);
        return (
          <g key={t}>
            <line x1={padL} y1={y} x2={padL + plotW} y2={y} stroke="#eaecf0" strokeWidth="1" />
            <text x={padL - 8} y={y + 4} textAnchor="end" className="vf-chart-axis-text">
              {t}
            </text>
          </g>
        );
      })}
      {[40, 60, 80, 100].map((h) => {
        const y = yHum(h);
        return (
          <text key={h} x={padL + plotW + 8} y={y + 4} textAnchor="start" className="vf-chart-axis-text">
            {h}%
          </text>
        );
      })}
      {rAsc.map((r, idx) => {
        const step = rAsc.length > 1 ? plotW / (rAsc.length - 1) : 0;
        const x = padL + (rAsc.length > 1 ? idx * step : plotW / 2) - 6;
        const barH = Math.max(2, (r.value / rMax) * (plotH * 0.6));
        return (
          <rect
            key={r.id}
            x={x}
            y={padT + plotH - barH}
            width="12"
            height={barH}
            rx="2"
            fill="#4b83e6"
            opacity="0.85"
          />
        );
      })}
      {hPts.length > 1 && (
        <polyline
          fill="none"
          stroke="#2563eb"
          strokeWidth="2"
          strokeDasharray="4 4"
          points={hPts.map((p) => `${p.x},${p.y}`).join(' ')}
        />
      )}
      {hPts.map((p, idx) => (
        <circle key={`h-${p.x}-${idx}`} cx={p.x} cy={p.y} r="3" fill="#2563eb" />
      ))}
      {tPts.length > 1 && (
        <polyline
          fill="none"
          stroke="#246b45"
          strokeWidth="2"
          points={tPts.map((p) => `${p.x},${p.y}`).join(' ')}
        />
      )}
      {tPts.map((p, idx) => (
        <circle key={`t-${p.x}-${idx}`} cx={p.x} cy={p.y} r="3" fill="#246b45" />
      ))}
      {labelIndices.map((idx) => {
        const p = labelSource[idx];
        if (!p) return null;
        return (
          <text
            key={`wx-${p.x}-${idx}`}
            x={p.x}
            y={height - 6}
            textAnchor="middle"
            className="vf-chart-axis-text"
          >
            {p.label}
          </text>
        );
      })}
    </svg>
  );
}

export function MonitoringPage({ authorization, farmId, timezone }: MonitoringPageProps) {
  const [activeTab, setActiveTab] = useState<MonitoringTabId>('field');
  const [zones, setZones] = useState<Zone[]>([]);
  const [zoneId, setZoneId] = useState('');
  const [timeWindow, setTimeWindow] = useState<TimeWindow>('7d');

  const [sources, setSources] = useState<SourceStatus[]>([]);
  const [observations, setObservations] = useState<Observation[]>([]);
  const [forecasts, setForecasts] = useState<WeatherForecast[]>([]);
  const [leafImages, setLeafImages] = useState<LeafImageObservation[]>([]);
  const [forecastMetricFilter, setForecastMetricFilter] = useState('');

  const [loading, setLoading] = useState(true);
  const [syncingWeather, setSyncingWeather] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!farmId) {
      setZones([]);
      setZoneId('');
      setSources([]);
      return;
    }
    let active = true;
    Promise.all([fetchZones(farmId, authorization), fetchSourcesStatus(farmId, authorization)])
      .then(([zoneList, sourceList]) => {
        if (!active) return;
        setZones(zoneList);
        setZoneId((prev) =>
          prev && zoneList.some((z) => z.id === prev) ? prev : (zoneList[0]?.id ?? '')
        );
        setSources(sourceList);
      })
      .catch(() => {
        if (active) setError(vi.dataRisk.loadError);
      });
    return () => {
      active = false;
    };
  }, [farmId, authorization]);

  const loadData = useCallback(async () => {
    if (!zoneId) {
      setObservations([]);
      setForecasts([]);
      setLeafImages([]);
      setLoading(false);
      return;
    }
    setLoading(true);
    setError('');
    const { from, to } = computeRange(timeWindow);
    try {
      if (activeTab === 'field') {
        const list = await fetchObservations(zoneId, authorization, { from, to });
        setObservations(list);
      } else if (activeTab === 'forecast') {
        const list = await fetchWeather(zoneId, authorization, {
          metric: forecastMetricFilter || undefined,
          from,
          to,
        });
        setForecasts(list);
      } else {
        const list = await fetchLeafImages(zoneId, authorization, { from, to });
        setLeafImages(list);
      }
    } catch {
      setError(vi.dataRisk.loadError);
    } finally {
      setLoading(false);
    }
  }, [zoneId, authorization, timeWindow, activeTab, forecastMetricFilter]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleSyncWeather = async () => {
    if (!zoneId) return;
    setSyncingWeather(true);
    setError('');
    try {
      await syncWeather(zoneId, authorization);
      await loadData();
    } catch {
      setError(vi.dataRisk.actionError);
    } finally {
      setSyncingWeather(false);
    }
  };

  const validObs = useMemo(
    () => observations.filter((o) => o.qualityStatus === 'VALID'),
    [observations]
  );

  const byMetric = useMemo(() => {
    const map = new Map<string, Observation[]>();
    for (const o of validObs) {
      const arr = map.get(o.metric) ?? [];
      arr.push(o);
      map.set(o.metric, arr);
    }
    return map;
  }, [validObs]);

  const tempSeries = byMetric.get('air_temperature') ?? [];
  const humSeries = byMetric.get('relative_humidity') ?? [];
  const rainSeries = byMetric.get('precipitation') ?? byMetric.get('rainfall') ?? [];
  const soil20Series = byMetric.get('soil_moisture_20cm') ?? byMetric.get('soil_moisture') ?? [];
  const soil40Series = byMetric.get('soil_moisture_40cm') ?? [];

  const latestTemp = tempSeries[0] ?? null;
  const latestHum = humSeries[0] ?? null;
  const latestRain = rainSeries[0] ?? null;
  const latestSoil20 = soil20Series[0] ?? null;

  const estimatedWetHours = useMemo(() => {
    if (humSeries.length === 0) return null;
    const recent24 = humSeries.slice(0, 24);
    return recent24.filter((h) => h.value >= 85).length;
  }, [humSeries]);

  const lastUpdatedAt = validObs[0]?.observedAt ?? forecasts[0]?.issuedAt ?? null;
  const sparkValues = (list: Observation[]) =>
    [...list]
      .slice(0, 14)
      .reverse()
      .map((item) => item.value);

  return (
    <div className="vf-page-stack">
      <div className="vf-underline-tabs" role="tablist" aria-label={vi.monitoring.tabsAria}>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'field'}
          className={`vf-underline-tab ${activeTab === 'field' ? 'is-active' : ''}`}
          onClick={() => setActiveTab('field')}
        >
          {vi.monitoring.tabField}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'forecast'}
          className={`vf-underline-tab ${activeTab === 'forecast' ? 'is-active' : ''}`}
          onClick={() => setActiveTab('forecast')}
        >
          {vi.monitoring.tabForecast}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'visual'}
          className={`vf-underline-tab ${activeTab === 'visual' ? 'is-active' : ''}`}
          onClick={() => setActiveTab('visual')}
        >
          {vi.monitoring.tabVisual}
        </button>
      </div>

      <div className="vf-toolbar">
        <div className="vf-toolbar-left">
          <select
            aria-label={vi.monitoring.selectZone}
            className="vf-toolbar-select"
            value={zoneId}
            onChange={(e) => setZoneId(e.target.value)}
          >
            {zones.length === 0 && <option value="">{vi.context.noZones}</option>}
            {zones.map((z) => (
              <option key={z.id} value={z.id}>
                {z.name}
              </option>
            ))}
          </select>

          <fieldset className="vf-segmented" aria-label={vi.riskPage.rangeAria}>
            <button
              type="button"
              className={`vf-seg-btn ${timeWindow === '24h' ? 'is-active' : ''}`}
              onClick={() => setTimeWindow('24h')}
            >
              24h
            </button>
            <button
              type="button"
              className={`vf-seg-btn ${timeWindow === '7d' ? 'is-active' : ''}`}
              onClick={() => setTimeWindow('7d')}
            >
              {vi.riskPage.range7d}
            </button>
            <button
              type="button"
              className={`vf-seg-btn ${timeWindow === '30d' ? 'is-active' : ''}`}
              onClick={() => setTimeWindow('30d')}
            >
              {vi.riskPage.range30d}
            </button>
          </fieldset>
        </div>

        <div className="vf-toolbar-right">
          <span className="vf-updated-label">
            {vi.monitoring.updatedPrefix}{' '}
            {lastUpdatedAt ? formatTimeOnly(lastUpdatedAt, timezone) : vi.common.emDash}
          </span>
          {activeTab === 'forecast' && (
            <Button
              className="vf-btn--compact"
              disabled={!zoneId || syncingWeather}
              onClick={handleSyncWeather}
            >
              {syncingWeather ? vi.dataRisk.syncingWeather : vi.dataRisk.syncWeather}
            </Button>
          )}
        </div>
      </div>

      {error && <StateNotice kind="error" message={error} />}
      {loading && observations.length === 0 && forecasts.length === 0 && leafImages.length === 0 && (
        <StateNotice kind="loading" message={vi.common.loading} />
      )}

      {activeTab === 'field' && (
        <>
          <div className="vf-kpi-grid vf-kpi-grid--5">
            <div className="vf-spark-card">
              <span className="vf-spark-title">{vi.monitoring.tempTitle}</span>
              <div className="vf-spark-value-row">
                <strong>{latestTemp ? formatCommaNumber(latestTemp.value, 1) : vi.common.emDash}</strong>
                <span>{vi.common.degCUnit}</span>
              </div>
              <Sparkline values={sparkValues(tempSeries)} />
              <span className="vf-spark-foot">
                {latestTemp ? formatTimeOnly(latestTemp.observedAt, timezone) : vi.monitoring.noReading}
              </span>
            </div>

            <div className="vf-spark-card">
              <span className="vf-spark-title">{vi.monitoring.humidityTitle}</span>
              <div className="vf-spark-value-row">
                <strong>{latestHum ? formatCommaNumber(latestHum.value, 0) : vi.common.emDash}</strong>
                <span>%</span>
              </div>
              <Sparkline values={sparkValues(humSeries)} />
              <span className="vf-spark-foot">
                {latestHum ? formatTimeOnly(latestHum.observedAt, timezone) : vi.monitoring.noReading}
              </span>
            </div>

            <div className="vf-spark-card">
              <span className="vf-spark-title">{vi.monitoring.rain24hTitle}</span>
              <div className="vf-spark-value-row">
                <strong>{latestRain ? formatCommaNumber(latestRain.value, 1) : vi.common.emDash}</strong>
                <span>mm</span>
              </div>
              <Sparkline values={sparkValues(rainSeries)} stroke="#4b83e6" />
              <div className="vf-spark-foot-split">
                <span>
                  {latestRain
                    ? `${vi.monitoring.rainLastPrefix} ${formatTimeOnly(latestRain.observedAt, timezone)}`
                    : vi.monitoring.noRainStation}
                </span>
                {!latestRain && <span className="vf-status-error">{vi.monitoring.disconnected}</span>}
              </div>
            </div>

            <div className="vf-spark-card">
              <div className="vf-spark-title-row">
                <span className="vf-spark-title">{vi.monitoring.leafWetTitle}</span>
                <span className="vf-tag-est">{vi.monitoring.estimated}</span>
              </div>
              <div className="vf-spark-value-row">
                <strong>{estimatedWetHours !== null ? estimatedWetHours : vi.common.emDash}</strong>
                <span>{vi.monitoring.hoursUnit}</span>
              </div>
              <Sparkline values={sparkValues(humSeries)} />
              <span className="vf-spark-foot">
                {latestHum ? formatTimeOnly(latestHum.observedAt, timezone) : vi.monitoring.noReading}
              </span>
            </div>

            <div className="vf-spark-card">
              <span className="vf-spark-title">{vi.monitoring.soil20Title}</span>
              <div className="vf-spark-value-row">
                <strong>{latestSoil20 ? formatCommaNumber(latestSoil20.value, 2) : vi.common.emDash}</strong>
                <span>{vi.common.soilMoistureUnit}</span>
              </div>
              <Sparkline values={sparkValues(soil20Series)} />
              <span className="vf-spark-foot">
                {latestSoil20 ? formatTimeOnly(latestSoil20.observedAt, timezone) : vi.monitoring.noReading}
              </span>
            </div>
          </div>

          <div className="vf-soil-sensor-row">
            <section className="vf-panel vf-soil-panel">
              <div className="vf-panel-head">
                <h2>{vi.monitoring.soilChartTitle}</h2>
                <span className="vf-muted-text">{vi.common.soilMoistureUnit}</span>
              </div>
              <div className="vf-legend-inline vf-legend-inline--left">
                <span>
                  <i className="vf-line-swatch is-green" /> {vi.monitoring.soil20Legend}
                </span>
                <span>
                  <i className="vf-line-swatch is-blue" /> {vi.monitoring.soil40Legend}
                </span>
                <span>
                  <i className="vf-line-swatch is-green-dashed" /> {vi.monitoring.soilFieldCap}
                </span>
                <span>
                  <i className="vf-line-swatch is-red-dashed" /> {vi.monitoring.soilIrrigate}
                </span>
              </div>
              {soil20Series.length === 0 && soil40Series.length === 0 ? (
                <StateNotice kind="empty" message={vi.monitoring.noSoilData} />
              ) : (
                <SoilMoistureChart series20={soil20Series} series40={soil40Series} timezone={timezone} />
              )}
            </section>

            <section className="vf-panel vf-sensor-panel">
              <div className="vf-panel-head">
                <h2>{vi.monitoring.sensorsTitle}</h2>
              </div>
              {sources.length === 0 ? (
                <StateNotice kind="empty" message={vi.dataRisk.noSources} />
              ) : (
                <div className="vf-sensor-list">
                  {sources.map((src) => {
                    const isOnline = src.status === 'ACTIVE' && src.validCount24h > 0;
                    return (
                      <div key={src.sourceId} className="vf-sensor-row">
                        <div>
                          <div className="vf-sensor-name">{src.name}</div>
                          <div className="vf-sensor-meta">
                            {src.sourceType} {vi.common.separator} {vi.monitoring.receivedPrefix}{' '}
                            {src.lastObservedAt ? formatTimeOnly(src.lastObservedAt, timezone) : vi.common.emDash}
                          </div>
                        </div>
                        <span className={`vf-sensor-status ${isOnline ? 'is-online' : 'is-offline'}`}>
                          <i className="vf-status-dot" />
                          {isOnline ? vi.monitoring.online : vi.monitoring.disconnected}
                        </span>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>
          </div>

          <section className="vf-panel">
            <div className="vf-panel-head">
              <h2>{vi.monitoring.weatherChartTitle}</h2>
            </div>
            <div className="vf-legend-inline vf-legend-inline--left">
              <span>
                <i className="vf-line-swatch is-green" /> {vi.monitoring.tempLegend}
              </span>
              <span>
                <i className="vf-line-swatch is-blue-dashed" /> {vi.monitoring.humidityLegend}
              </span>
              <span>
                <i className="vf-bar-swatch" /> {vi.monitoring.rainLegend}
              </span>
            </div>
            {tempSeries.length === 0 && humSeries.length === 0 ? (
              <StateNotice kind="empty" message={vi.dataRisk.noObservations} />
            ) : (
              <WeatherComboChart
                temps={tempSeries}
                hums={humSeries}
                rains={rainSeries}
                timezone={timezone}
              />
            )}
          </section>
        </>
      )}

      {activeTab === 'forecast' && (
        <section className="vf-panel">
          <div className="vf-panel-head">
            <div>
              <h2>{vi.dataRisk.weatherTitle}</h2>
              <p className="vf-panel-sub">{vi.dataRisk.weatherSubtitle}</p>
            </div>
            <div className="vf-inline-filter">
              <SelectField
                id="weather-metric-filter"
                label={vi.dataRisk.metricFilter}
                value={forecastMetricFilter}
                onChange={(e) => setForecastMetricFilter(e.target.value)}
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
              <table className="vf-table vf-table--clean">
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
                        {formatCommaNumber(item.value, 1)} {item.unit}
                      </td>
                      <td>
                        <StatusBadge
                          label={item.qualityStatus}
                          tone={item.qualityStatus === 'VALID' ? 'success' : 'warning'}
                        />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}

      {activeTab === 'visual' && (
        <section className="vf-panel">
          <div className="vf-panel-head">
            <div>
              <h2>{vi.monitoring.visualTitle}</h2>
              <p className="vf-panel-sub">{vi.monitoring.visualSub}</p>
            </div>
          </div>

          {leafImages.length === 0 ? (
            <StateNotice kind="empty" message={vi.monitoring.noLeafImages} />
          ) : (
            <div className="vf-table-wrap">
              <table className="vf-table vf-table--clean">
                <thead>
                  <tr>
                    <th>{vi.monitoring.colCapturedAt}</th>
                    <th>{vi.monitoring.colFileUri}</th>
                    <th>{vi.monitoring.colProcessing}</th>
                    <th>{vi.monitoring.colPredicted}</th>
                    <th>{vi.monitoring.colConfidence}</th>
                    <th>{vi.monitoring.colModel}</th>
                  </tr>
                </thead>
                <tbody>
                  {leafImages.map((img) => (
                    <tr key={img.id}>
                      <td>{formatDateTime(img.capturedAt, timezone)}</td>
                      <td>{img.fileUri}</td>
                      <td>
                        <StatusBadge
                          label={img.processingStatus}
                          tone={
                            img.processingStatus === 'SUCCEEDED'
                              ? 'success'
                              : img.processingStatus === 'PENDING'
                                ? 'warning'
                                : 'danger'
                          }
                        />
                      </td>
                      <td>{formatAiClass(img.predictedClass)}</td>
                      <td>
                        {img.confidence !== null
                          ? `${Math.round(img.confidence * 100)}%`
                          : vi.common.emDash}
                      </td>
                      <td>{img.modelVersion ?? vi.common.emDash}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}
    </div>
  );
}
