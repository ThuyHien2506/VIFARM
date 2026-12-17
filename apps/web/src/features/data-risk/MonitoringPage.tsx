import { useEffect, useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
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
  type SensorChannel,
  type WeatherForecast,
  fetchLeafImages,
  fetchLeafImageFile,
  fetchObservationVersion,
  fetchObservations,
  fetchSensorChannels,
  fetchSourcesStatus,
  fetchWeather,
  syncWeather,
} from './api';

type MonitoringPageProps = {
  csrfToken: string;
  farmId: string;
  timezone: string;
};

type MonitoringTabId = 'field' | 'forecast' | 'visual';
type TimeWindow = '24h' | '7d' | '30d';
const EMPTY_ZONES: Zone[] = [];
const EMPTY_SOURCES: SourceStatus[] = [];
const EMPTY_OBSERVATIONS: Observation[] = [];
const EMPTY_CHANNELS: SensorChannel[] = [];
const EMPTY_FORECASTS: WeatherForecast[] = [];
const EMPTY_IMAGES: LeafImageObservation[] = [];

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
  const yMin = 0;
  const yMax = Math.max(0.5, ...series20.map((item) => item.value), ...series40.map((item) => item.value));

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
  const ticksY = Array.from({ length: 6 }, (_, index) => (yMax * index) / 5);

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

export function MonitoringPage({ csrfToken, farmId, timezone }: MonitoringPageProps) {
  const queryClient = useQueryClient();
  const [activeTab, setActiveTab] = useState<MonitoringTabId>('field');
  const [zoneId, setZoneId] = useState('');
  const [timeWindow, setTimeWindow] = useState<TimeWindow>('7d');
  const [imageUrls, setImageUrls] = useState<Record<string, string>>({});
  const [forecastMetricFilter, setForecastMetricFilter] = useState('');
  const [syncingWeather, setSyncingWeather] = useState(false);
  const [actionError, setActionError] = useState('');

  const zonesQuery = useQuery({
    queryKey: ['farms', farmId, 'zones', csrfToken],
    queryFn: () => fetchZones(farmId, csrfToken),
    enabled: Boolean(farmId),
    staleTime: 60_000,
  });
  const zones = zonesQuery.data ?? EMPTY_ZONES;
  const sourcesQuery = useQuery({
    queryKey: ['farms', farmId, 'sources', csrfToken],
    queryFn: () => fetchSourcesStatus(farmId, csrfToken),
    enabled: Boolean(farmId) && activeTab === 'field',
    refetchInterval: 60_000,
  });
  const sources = sourcesQuery.data ?? EMPTY_SOURCES;
  const versionQuery = useQuery({
    queryKey: ['zones', zoneId, 'observations-version', csrfToken],
    queryFn: () => fetchObservationVersion(zoneId, csrfToken),
    enabled: Boolean(zoneId) && activeTab === 'field',
    refetchInterval: 30_000,
  });
  const observationsQuery = useQuery({
    queryKey: ['zones', zoneId, 'observations', timeWindow, versionQuery.data?.lastReceivedAt, csrfToken],
    queryFn: () => fetchObservations(zoneId, csrfToken, { ...computeRange(timeWindow), limit: 5000 }),
    enabled: Boolean(zoneId) && activeTab === 'field' && versionQuery.isSuccess,
    refetchOnWindowFocus: false,
  });
  const observations = observationsQuery.data ?? EMPTY_OBSERVATIONS;
  const channelsQuery = useQuery({
    queryKey: ['zones', zoneId, 'sensor-channels', csrfToken],
    queryFn: () => fetchSensorChannels(zoneId, csrfToken),
    enabled: Boolean(zoneId) && activeTab === 'field',
    staleTime: 60_000,
  });
  const sensorChannels = channelsQuery.data ?? EMPTY_CHANNELS;
  const forecastsQuery = useQuery({
    queryKey: ['zones', zoneId, 'weather', timeWindow, forecastMetricFilter, csrfToken],
    queryFn: () => fetchWeather(zoneId, csrfToken, {
      metric: forecastMetricFilter || undefined,
      ...computeRange(timeWindow),
    }),
    enabled: Boolean(zoneId) && activeTab === 'forecast',
  });
  const forecasts = forecastsQuery.data ?? EMPTY_FORECASTS;
  const leafImagesQuery = useQuery({
    queryKey: ['zones', zoneId, 'leaf-images', timeWindow, csrfToken],
    queryFn: () => fetchLeafImages(zoneId, csrfToken, computeRange(timeWindow)),
    enabled: Boolean(zoneId) && activeTab === 'visual',
    refetchInterval: 30_000,
  });
  const leafImages = leafImagesQuery.data ?? EMPTY_IMAGES;
  const loading = Boolean(zoneId) && (activeTab === 'field'
    ? versionQuery.isPending || observationsQuery.isPending
    : activeTab === 'forecast' ? forecastsQuery.isPending : leafImagesQuery.isPending);
  const activeQueries = activeTab === 'field'
    ? [zonesQuery, sourcesQuery, versionQuery, observationsQuery, channelsQuery]
    : activeTab === 'forecast' ? [zonesQuery, forecastsQuery] : [zonesQuery, leafImagesQuery];
  const error = actionError || (activeQueries.some((query) => query.isError)
    ? vi.dataRisk.loadError : '');

  useEffect(() => {
    if (!farmId) setZoneId('');
    else if (zonesQuery.isSuccess) {
      setZoneId((previous) => previous && zones.some((zone) => zone.id === previous)
        ? previous : (zones[0]?.id ?? ''));
    }
  }, [farmId, zonesQuery.isSuccess, zones]);

  useEffect(() => {
    if (activeTab !== 'visual') return;
    let disposed = false;
    const created: string[] = [];
    void Promise.all(leafImages.filter((image) => image.fileUri.startsWith('stored/')).map(async (image) => {
      try {
        const blob = await fetchLeafImageFile(image.id);
        if (!blob || disposed) return null;
        const url = URL.createObjectURL(blob);
        created.push(url);
        return [image.id, url] as const;
      } catch { return null; }
    })).then((items) => {
      if (!disposed) setImageUrls(Object.fromEntries(items.filter((item) => item !== null)));
    });
    return () => {
      disposed = true;
      created.forEach((url) => { URL.revokeObjectURL(url); });
    };
  }, [activeTab, leafImages]);

  const handleSyncWeather = async () => {
    if (!zoneId) return;
    setSyncingWeather(true);
    setActionError('');
    try {
      await syncWeather(zoneId, csrfToken);
      await queryClient.invalidateQueries({ queryKey: ['zones', zoneId, 'weather'] });
    } catch {
      setActionError(vi.dataRisk.actionError);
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
  const allRainSeries = byMetric.get('rainfall_1h') ?? [];
  const rainSeries = allRainSeries.filter((item) => item.sourceId === allRainSeries[0]?.sourceId);
  const soilChannels = sensorChannels.filter((channel) => channel.metric === 'soil_moisture'
    && channel.status === 'ACTIVE' && channel.depthFromM !== null)
    .sort((a, b) => (a.depthFromM ?? 0) - (b.depthFromM ?? 0));
  const soilMeasurements = byMetric.get('soil_moisture') ?? [];
  const soil20Series = soilMeasurements.filter((item) => item.sensorChannelId === soilChannels[0]?.id);
  const soil40Series = soilMeasurements.filter((item) => item.sensorChannelId === soilChannels[1]?.id);
  const depthLabel = (channel: SensorChannel | undefined) => channel?.depthFromM !== null
    && channel?.depthFromM !== undefined && channel.depthToM !== null
    ? `${Math.round(channel.depthFromM * 100)}-${Math.round(channel.depthToM * 100)} cm`
    : vi.monitoring.noSoilChannel;

  const latestTemp = tempSeries[0] ?? null;
  const latestHum = humSeries[0] ?? null;
  const rain24h = rainSeries.filter((item) => new Date(item.observedAt).getTime() >= Date.now() - 24 * 3600_000);
  const rainByHour = new Map<string, number>();
  rain24h.forEach((item) => {
    if (!rainByHour.has(item.observedAt)) rainByHour.set(item.observedAt, item.value);
  });
  const rain24hTotal = rainByHour.size ? [...rainByHour.values()].reduce((sum, value) => sum + value, 0) : null;
  const rain24hComplete = rainByHour.size >= 24;

  const estimatedWetHours = useMemo(() => {
    const cutoff = Date.now() - 24 * 3600_000;
    const direct = byMetric.get('leaf_wetness_1h') ?? [];
    const wetByHour = new Map<string, { minutes: number; estimated: boolean }>();
    humSeries.filter((h) => new Date(h.observedAt).getTime() >= cutoff).reverse().forEach((h) => {
      wetByHour.set(h.observedAt, { minutes: h.value >= 90 ? 60 : 0, estimated: true });
    });
    direct.filter((h) => new Date(h.observedAt).getTime() >= cutoff).reverse().forEach((h) => {
      wetByHour.set(h.observedAt, { minutes: h.value, estimated: false });
    });
    if (wetByHour.size === 0) return null;
    return { hours: [...wetByHour.values()].reduce((sum, h) => sum + h.minutes, 0) / 60,
      estimated: [...wetByHour.values()].some((h) => h.estimated), covered: wetByHour.size };
  }, [humSeries, byMetric]);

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
          <div className="vf-kpi-grid">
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
                <strong>{rain24hTotal !== null ? formatCommaNumber(rain24hTotal, 1) : vi.common.emDash}</strong>
                <span>mm</span>
              </div>
              <Sparkline values={sparkValues(rainSeries)} stroke="#4b83e6" />
              <div className="vf-spark-foot-split">
                <span>
                  {rain24hComplete ? vi.monitoring.rainComplete
                    : `${vi.monitoring.rainPartialPrefix} ${rainByHour.size}/24 ${vi.monitoring.hoursUnit}`}
                </span>
              </div>
            </div>

            <div className="vf-spark-card">
              <div className="vf-spark-title-row">
                <span className="vf-spark-title">{vi.monitoring.leafWetTitle}</span>
                {estimatedWetHours?.estimated && <span className="vf-tag-est">{vi.monitoring.estimated}</span>}
              </div>
              <div className="vf-spark-value-row">
                <strong>{estimatedWetHours ? formatCommaNumber(estimatedWetHours.hours, 1) : vi.common.emDash}</strong>
                <span>{vi.monitoring.hoursUnit}</span>
              </div>
              <Sparkline values={sparkValues(humSeries)} />
              <span className="vf-spark-foot">
                {estimatedWetHours?.covered === 24 ? vi.monitoring.leafWet24h
                  : `${vi.monitoring.leafWetPartialPrefix} ${estimatedWetHours?.covered ?? 0}/24 ${vi.monitoring.hoursUnit}`}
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
                  <i className="vf-line-swatch is-green" /> {depthLabel(soilChannels[0])}
                </span>
                <span>
                  <i className="vf-line-swatch is-blue" /> {depthLabel(soilChannels[1])}
                </span>
              </div>
              {soilChannels.length > 2 && <p className="vf-muted-text">{vi.monitoring.soilChartFirstTwo}</p>}
              {soil20Series.length === 0 && soil40Series.length === 0 ? (
                <StateNotice kind="empty" message={vi.monitoring.noSoilData} />
              ) : (
                <SoilMoistureChart series20={soil20Series} series40={soil40Series} timezone={timezone} />
              )}
              {soilChannels.length > 0 && (
                <div className="vf-table-wrap">
                  <table className="vf-table vf-table--clean">
                    <thead><tr><th>{vi.monitoring.soilLayer}</th><th>{vi.dataRisk.valueCol}</th><th>{vi.dataRisk.observedAt}</th></tr></thead>
                    <tbody>{soilChannels.map((channel) => {
                      const latest = soilMeasurements.find((item) => item.sensorChannelId === channel.id);
                      return <tr key={channel.id}>
                        <td>{depthLabel(channel)}</td>
                        <td>{latest ? `${formatCommaNumber(latest.value, 3)} ${vi.common.soilMoistureUnit}` : vi.common.emDash}</td>
                        <td>{latest ? formatDateTime(latest.observedAt, timezone) : vi.monitoring.noReading}</td>
                      </tr>;
                    })}</tbody>
                  </table>
                </div>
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
                          {isOnline ? vi.monitoring.recentData : vi.monitoring.noRecentData}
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
                      <td>{imageUrls[img.id]
                        ? <a href={imageUrls[img.id]} target="_blank" rel="noreferrer"><img src={imageUrls[img.id]} alt={vi.monitoring.leafImageAlt} style={{ width: 72, height: 52, objectFit: 'cover' }} /></a>
                        : vi.monitoring.imageUnavailable}</td>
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
