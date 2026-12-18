import { useEffect, useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import vi from '../../locales/vi.json';
import { Button } from '../../shared/components/Button';
import { StateNotice } from '../../shared/components/StateNotice';
import { StatusBadge } from '../../shared/components/StatusBadge';
import {
  formatAiClass,
  formatCommaNumber,
  formatDateTime,
  formatMetricName,
  formatShortDate,
  formatShortDateTime,
  formatTimeOnly,
} from '../../shared/utils/format';
import { type CropCycle, type Zone, fetchCycles, fetchZones } from '../farm-context/api';
import {
  type LeafImageObservation,
  type Observation,
  type SourceStatus,
  type SensorChannel,
  type WeatherForecast,
  fetchHourlyWeatherPage,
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
type ForecastWindow = '24h' | '72h';
const EMPTY_ZONES: Zone[] = [];
const EMPTY_SOURCES: SourceStatus[] = [];
const EMPTY_OBSERVATIONS: Observation[] = [];
const EMPTY_CHANNELS: SensorChannel[] = [];
const EMPTY_FORECASTS: WeatherForecast[] = [];
const EMPTY_IMAGES: LeafImageObservation[] = [];
const EMPTY_CYCLES: CropCycle[] = [];
const LOG_PAGE_SIZE = 20;
const FORECAST_PAGE_SIZE = 20;

function computeRange(windowKey: TimeWindow): { from: string; to: string } {
  const now = new Date();
  const hours = windowKey === '24h' ? 24 : windowKey === '7d' ? 24 * 7 : 24 * 30;
  const from = new Date(now.getTime() - hours * 3600_000);
  return { from: from.toISOString(), to: now.toISOString() };
}

function computeForecastRange(windowKey: ForecastWindow): { from: string; to: string } {
  const now = new Date();
  const hours = windowKey === '24h' ? 24 : 72;
  return { from: now.toISOString(), to: new Date(now.getTime() + hours * 3600_000).toISOString() };
}

function ForecastMetricChart({ forecasts, metric, title, unit, timezone, color, bars = false }: {
  forecasts: WeatherForecast[];
  metric: string;
  title: string;
  unit: string;
  timezone: string;
  color: string;
  bars?: boolean;
}) {
  const points = forecasts
    .filter((item) => item.metric === metric && item.qualityStatus === 'VALID')
    .sort((a, b) => new Date(a.validAt).getTime() - new Date(b.validAt).getTime());
  if (points.length === 0) return null;
  const width = 600;
  const left = 32;
  const right = 12;
  const top = 16;
  const bottom = 128;
  const values = points.map((item) => item.value);
  const low = bars ? 0 : Math.min(...values);
  const high = Math.max(...values);
  const span = high - low || 1;
  const firstTime = new Date(points[0].validAt).getTime();
  const lastTime = new Date(points[points.length - 1].validAt).getTime();
  const x = (point: WeatherForecast) => left + (new Date(point.validAt).getTime() - firstTime)
    / (lastTime - firstTime || 1) * (width - left - right);
  const y = (value: number) => bottom - (value - low) / span * (bottom - top);
  const tickIndexes = [...new Set([0, Math.floor((points.length - 1) / 3),
    Math.floor(2 * (points.length - 1) / 3), points.length - 1])];
  const barWidth = Math.min(9, (width - left - right) / points.length * 0.7);
  return <div className="vf-forecast-chart-card">
    <div className="vf-forecast-chart-head">
      <strong>{title}</strong>
      <span>{formatCommaNumber(low, 1)}-{formatCommaNumber(high, 1)} {unit}</span>
    </div>
    <svg className="vf-forecast-chart" viewBox={`0 0 ${width} 140`} role="img" aria-label={title}>
      {[top, (top + bottom) / 2, bottom].map((lineY) =>
        <line key={lineY} x1={left} x2={width - right} y1={lineY} y2={lineY} className="vf-forecast-gridline" />)}
      {bars ? points.map((point) => <rect key={point.id} x={x(point) - barWidth / 2}
        y={y(point.value)} width={barWidth} height={Math.max(0, bottom - y(point.value))}
        fill={color} />) : <polyline fill="none" stroke={color} strokeWidth="2.5"
          strokeLinejoin="round" strokeLinecap="round"
          points={points.map((point) => `${x(point)},${y(point.value)}`).join(' ')} />}
    </svg>
    <div className="vf-forecast-axis">
      {tickIndexes.map((index) => <span key={index}>
        {formatShortDateTime(points[index].validAt, timezone)}
      </span>)}
    </div>
  </div>;
}

function SensorOverviewRow({ label, metricLabel, observedAt, timezone }: {
  label: string;
  metricLabel: string;
  observedAt: string | null;
  timezone: string;
}) {
  const hasRecentReading = observedAt !== null
    && new Date(observedAt).getTime() >= Date.now() - 24 * 3600_000;
  return <div className="vf-sensor-row">
    <div className="vf-sensor-description">
      <div className="vf-sensor-name">{label}</div>
      <div className="vf-sensor-meta">
        {metricLabel} {vi.common.separator} {vi.monitoring.receivedPrefix}{' '}
        {observedAt ? formatDateTime(observedAt, timezone) : vi.common.emDash}
      </div>
    </div>
    <span className={`vf-sensor-status ${hasRecentReading ? 'is-recent' : observedAt ? 'is-stale' : 'is-missing'}`}>
      <i className="vf-status-dot" />
      {hasRecentReading ? vi.monitoring.recentReading
        : observedAt ? vi.monitoring.staleReading : vi.monitoring.noRecentReading}
    </span>
  </div>;
}

function latestPerHour(list: Observation[]): Observation[] {
  const byHour = new Map<number, Observation>();
  for (const item of list) {
    const hour = Math.floor(new Date(item.observedAt).getTime() / 3600_000);
    const previous = byHour.get(hour);
    if (!previous || item.receivedAt > previous.receivedAt) byHour.set(hour, item);
  }
  return [...byHour.values()].sort((a, b) =>
    new Date(a.observedAt).getTime() - new Date(b.observedAt).getTime());
}

function chartDayTicks(minTime: number, maxTime: number, timezone: string,
                       padLeft: number, plotWidth: number): Array<{ label: string; x: number }> {
  if (!Number.isFinite(minTime) || !Number.isFinite(maxTime)) return [];
  const days: Array<{ label: string; start: number; end: number }> = [];
  let label = formatShortDate(new Date(minTime).toISOString(), timezone);
  let start = minTime;
  for (let time = Math.ceil(minTime / 3600_000) * 3600_000; time <= maxTime; time += 3600_000) {
    const nextLabel = formatShortDate(new Date(time).toISOString(), timezone);
    if (nextLabel !== label) {
      days.push({ label, start, end: time });
      label = nextLabel;
      start = time;
    }
  }
  days.push({ label, start, end: maxTime });
  const span = Math.max(1, maxTime - minTime);
  const maxLabels = Math.max(2, Math.floor(plotWidth / 75));
  const step = Math.max(1, Math.ceil(days.length / maxLabels));
  const ticks: Array<{ label: string; x: number; width: number }> = [];
  for (let index = 0; index < days.length; index++) {
    if (index % step !== 0 && index !== days.length - 1) continue;
    const day = days[index];
    const x = padLeft + (((day.start + day.end) / 2 - minTime) / span) * plotWidth;
    const width = ((day.end - day.start) / span) * plotWidth;
    const previous = ticks[ticks.length - 1];
    if (previous && x - previous.x < 55) {
      if (width > previous.width) ticks[ticks.length - 1] = { label: day.label, x, width };
    } else {
      ticks.push({ label: day.label, x, width });
    }
  }
  return ticks.map(({ label: tickLabel, x }) => ({ label: tickLabel, x }));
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
  const shallow = latestPerHour(series20);
  const deep = latestPerHour(series40);
  const allValues = [...shallow, ...deep].map((item) => item.value);
  const dataMin = Math.min(...allValues);
  const dataMax = Math.max(...allValues);
  const yMin = Math.max(0, Math.floor((dataMin - 0.02) / 0.02) * 0.02);
  const yMax = Math.min(1, Math.ceil((dataMax + 0.02) / 0.02) * 0.02);
  const allTimes = [...shallow, ...deep].map((item) => new Date(item.observedAt).getTime());
  const minTime = Math.min(...allTimes);
  const maxTime = Math.max(...allTimes);
  const timeSpan = Math.max(1, maxTime - minTime);
  const xAt = (time: number) => padL + ((time - minTime) / timeSpan) * plotW;

  const yPos = (val: number) => {
    const clamped = Math.max(yMin, Math.min(yMax, val));
    return padT + plotH - ((clamped - yMin) / (yMax - yMin)) * plotH;
  };

  const toPoints = (list: Observation[]) => {
    if (list.length === 0) return [];
    return list.map((item) => ({
      time: new Date(item.observedAt).getTime(),
      x: xAt(new Date(item.observedAt).getTime()),
      y: yPos(item.value),
    }));
  };

  const pts20 = toPoints(shallow);
  const pts40 = toPoints(deep);
  const lineSegments = (points: typeof pts20) => {
    const segments: typeof pts20[] = [];
    let current: typeof pts20 = [];
    for (const point of points) {
      if (current.length > 0 && point.time - current[current.length - 1].time > 2 * 3600_000) {
        segments.push(current);
        current = [];
      }
      current.push(point);
    }
    if (current.length > 0) segments.push(current);
    return segments;
  };
  const ticksY = Array.from({ length: 5 }, (_, index) => yMin + ((yMax - yMin) * index) / 4);
  const dayTicks = chartDayTicks(minTime, maxTime, timezone, padL, plotW);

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
      {lineSegments(pts40).filter((segment) => segment.length > 1).map((segment, index) => (
        <polyline key={`deep-${index}`}
          fill="none"
          stroke="#2563eb"
          strokeWidth="2"
          points={segment.map((p) => `${p.x},${p.y}`).join(' ')}
        />
      ))}
      {lineSegments(pts20).filter((segment) => segment.length > 1).map((segment, index) => (
        <polyline key={`shallow-${index}`}
          fill="none"
          stroke="#246b45"
          strokeWidth="2"
          points={segment.map((p) => `${p.x},${p.y}`).join(' ')}
        />
      ))}
      {dayTicks.map((tick) => (
          <text
            key={`x-${tick.label}`}
            x={tick.x}
            y={height - 6}
            textAnchor="middle"
            className="vf-chart-axis-text"
          >
            {tick.label}
          </text>
      ))}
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

  const tAsc = latestPerHour(temps);
  const hAsc = latestPerHour(hums);
  const rAsc = latestPerHour(rains);
  const allTimes = [...tAsc, ...hAsc, ...rAsc].map((item) => new Date(item.observedAt).getTime());
  const minTime = Math.min(...allTimes);
  const maxTime = Math.max(...allTimes);
  const timeSpan = Math.max(1, maxTime - minTime);
  const xAt = (time: number) => padL + ((time - minTime) / timeSpan) * plotW;
  const mapPoints = (list: Observation[], yFn: (v: number) => number) => list.map((item) => ({
    time: new Date(item.observedAt).getTime(),
    x: xAt(new Date(item.observedAt).getTime()),
    y: yFn(item.value),
  }));
  const tPts = mapPoints(tAsc, yTemp);
  const hPts = mapPoints(hAsc, yHum);
  const rMax = Math.max(10, ...rAsc.map((r) => r.value));
  const rainBarWidth = Math.min(12, Math.max(3, (plotW * 3600_000 / timeSpan) * 0.7));
  const lineSegments = (points: ReturnType<typeof mapPoints>) => {
    const segments: typeof points[] = [];
    let current: typeof points = [];
    for (const point of points) {
      if (current.length > 0 && point.time - current[current.length - 1].time > 2 * 3600_000) {
        segments.push(current);
        current = [];
      }
      current.push(point);
    }
    if (current.length > 0) segments.push(current);
    return segments;
  };
  const dayTicks = chartDayTicks(minTime, maxTime, timezone, padL, plotW);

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
      {rAsc.map((r) => {
        if (r.value <= 0) return null;
        const x = xAt(new Date(r.observedAt).getTime()) - rainBarWidth / 2;
        const barH = (r.value / rMax) * (plotH * 0.6);
        return (
          <rect
            key={r.id}
            x={x}
            y={padT + plotH - barH}
            width={rainBarWidth}
            height={barH}
            rx="2"
            fill="#4b83e6"
            opacity="0.85"
          />
        );
      })}
      {lineSegments(hPts).filter((segment) => segment.length > 1).map((segment, index) => (
        <polyline key={`humidity-${index}`}
          fill="none"
          stroke="#2563eb"
          strokeWidth="2"
          strokeDasharray="4 4"
          points={segment.map((p) => `${p.x},${p.y}`).join(' ')}
        />
      ))}
      {lineSegments(tPts).filter((segment) => segment.length > 1).map((segment, index) => (
        <polyline key={`temperature-${index}`}
          fill="none"
          stroke="#246b45"
          strokeWidth="2"
          points={segment.map((p) => `${p.x},${p.y}`).join(' ')}
        />
      ))}
      {dayTicks.map((tick) => (
          <text
            key={`wx-${tick.label}`}
            x={tick.x}
            y={height - 6}
            textAnchor="middle"
            className="vf-chart-axis-text"
          >
            {tick.label}
          </text>
      ))}
    </svg>
  );
}

export function MonitoringPage({ csrfToken, farmId, timezone }: MonitoringPageProps) {
  const queryClient = useQueryClient();
  const [activeTab, setActiveTab] = useState<MonitoringTabId>('field');
  const [zoneId, setZoneId] = useState('');
  const [timeWindow, setTimeWindow] = useState<TimeWindow>('7d');
  const [forecastWindow, setForecastWindow] = useState<ForecastWindow>('72h');
  const [forecastPageIndex, setForecastPageIndex] = useState(0);
  const [logChannelFilter, setLogChannelFilter] = useState('');
  const [logPage, setLogPage] = useState(0);
  const [imageUrls, setImageUrls] = useState<Record<string, string>>({});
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
    queryKey: ['zones', zoneId, 'weather', 'hourly', forecastWindow, forecastPageIndex, csrfToken],
    queryFn: () => fetchHourlyWeatherPage(zoneId, csrfToken, {
      ...computeForecastRange(forecastWindow),
      page: forecastPageIndex,
      size: FORECAST_PAGE_SIZE,
    }),
    enabled: Boolean(zoneId) && activeTab === 'forecast',
  });
  const forecastPage = forecastsQuery.data;
  const chartQuery = useQuery({
    queryKey: ['zones', zoneId, 'weather', 'chart', forecastWindow, csrfToken],
    queryFn: () => fetchWeather(zoneId, csrfToken, computeForecastRange(forecastWindow)),
    enabled: Boolean(zoneId) && activeTab === 'forecast',
  });
  const forecasts = (chartQuery.data ?? EMPTY_FORECASTS).filter((item) =>
    item.issuedAt === forecastPage?.latestIssuedAt);
  const leafImagesQuery = useQuery({
    queryKey: ['zones', zoneId, 'leaf-images', timeWindow, csrfToken],
    queryFn: () => fetchLeafImages(zoneId, csrfToken, computeRange(timeWindow)),
    enabled: Boolean(zoneId) && activeTab === 'visual',
    refetchInterval: 30_000,
  });
  const leafImages = leafImagesQuery.data ?? EMPTY_IMAGES;
  const cyclesQuery = useQuery({
    queryKey: ['zones', zoneId, 'cycles', csrfToken],
    queryFn: () => fetchCycles(zoneId, csrfToken),
    enabled: Boolean(zoneId) && activeTab === 'visual',
    staleTime: 60_000,
  });
  const cycles = cyclesQuery.data ?? EMPTY_CYCLES;
  const loading = Boolean(zoneId) && (activeTab === 'field'
    ? versionQuery.isPending || observationsQuery.isPending
    : activeTab === 'forecast' ? forecastsQuery.isPending || chartQuery.isPending
      : leafImagesQuery.isPending || cyclesQuery.isPending);
  const activeQueries = activeTab === 'field'
    ? [zonesQuery, sourcesQuery, versionQuery, observationsQuery, channelsQuery]
    : activeTab === 'forecast' ? [zonesQuery, forecastsQuery, chartQuery]
      : [zonesQuery, leafImagesQuery, cyclesQuery];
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
      setForecastPageIndex(0);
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
  const sourceGroups = sensorChannels.reduce((groups, channel) => {
    const channels = groups.get(channel.sourceId) ?? [];
    channels.push(channel);
    groups.set(channel.sourceId, channels);
    return groups;
  }, new Map<string, SensorChannel[]>());
  const depthLabel = (channel: SensorChannel | undefined) => channel?.depthFromM !== null
    && channel?.depthFromM !== undefined && channel.depthToM !== null
    ? `${Math.round(channel.depthFromM * 100)}-${Math.round(channel.depthToM * 100)} cm`
    : vi.monitoring.noSoilChannel;
  const channelLabel = (channel: SensorChannel) => channel.metric === 'soil_moisture'
    ? `${vi.monitoring.soilLayer} ${depthLabel(channel)}`
    : `${formatMetricName(channel.metric)} ${vi.common.separator} ${channel.channelKey}`;
  const sourceName = (sourceId: string) => sources.find((source) => source.sourceId === sourceId)?.name
    ?? vi.common.emDash;
  const loggedObservations = useMemo(() => observations
    .filter((item) => !logChannelFilter || item.sensorChannelId === logChannelFilter)
    .sort((a, b) => new Date(b.observedAt).getTime() - new Date(a.observedAt).getTime()),
  [observations, logChannelFilter]);
  const logPageCount = Math.ceil(loggedObservations.length / LOG_PAGE_SIZE);
  const visibleLogPage = Math.min(logPage, Math.max(0, logPageCount - 1));
  const pageObservations = loggedObservations.slice(
    visibleLogPage * LOG_PAGE_SIZE, (visibleLogPage + 1) * LOG_PAGE_SIZE
  );

  const latestTemp = tempSeries[0] ?? null;
  const latestHum = humSeries[0] ?? null;
  const latestShallowSoil = soil20Series[0] ?? null;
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

  const latestPageEvent = activeTab === 'field' ? validObs[0]?.observedAt
    : activeTab === 'forecast' ? forecastPage?.latestIssuedAt : leafImages[0]?.capturedAt;
  const latestPageEventLabel = activeTab === 'field' ? vi.monitoring.latestReadingPrefix
    : activeTab === 'forecast' ? vi.monitoring.latestForecastPrefix : vi.monitoring.latestImagePrefix;
  const rainyHours = forecasts.filter((item) => item.metric === 'precipitation'
    && item.qualityStatus === 'VALID' && item.value > 0);
  const peakWind = forecasts.filter((item) => item.metric === 'wind_speed'
    && item.qualityStatus === 'VALID').reduce<WeatherForecast | null>(
    (peak, item) => !peak || item.value > peak.value ? item : peak, null);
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
            onChange={(e) => { setZoneId(e.target.value); setLogChannelFilter(''); setLogPage(0); setForecastPageIndex(0); }}
          >
            {zones.length === 0 && <option value="">{vi.context.noZones}</option>}
            {zones.map((z) => (
              <option key={z.id} value={z.id}>
                {z.name}
              </option>
            ))}
          </select>

          {activeTab === 'forecast' ? <fieldset className="vf-segmented" aria-label={vi.monitoring.forecastRangeAria}>
            <button type="button" className={`vf-seg-btn ${forecastWindow === '24h' ? 'is-active' : ''}`}
              onClick={() => { setForecastWindow('24h'); setForecastPageIndex(0); }}>24h</button>
            <button type="button" className={`vf-seg-btn ${forecastWindow === '72h' ? 'is-active' : ''}`}
              onClick={() => { setForecastWindow('72h'); setForecastPageIndex(0); }}>72h</button>
          </fieldset> : <fieldset className="vf-segmented" aria-label={vi.riskPage.rangeAria}>
            <button
              type="button"
              className={`vf-seg-btn ${timeWindow === '24h' ? 'is-active' : ''}`}
              onClick={() => { setTimeWindow('24h'); setLogPage(0); }}
            >
              24h
            </button>
            <button
              type="button"
              className={`vf-seg-btn ${timeWindow === '7d' ? 'is-active' : ''}`}
              onClick={() => { setTimeWindow('7d'); setLogPage(0); }}
            >
              {vi.riskPage.range7d}
            </button>
            <button
              type="button"
              className={`vf-seg-btn ${timeWindow === '30d' ? 'is-active' : ''}`}
              onClick={() => { setTimeWindow('30d'); setLogPage(0); }}
            >
              {vi.riskPage.range30d}
            </button>
          </fieldset>}
        </div>

        <div className="vf-toolbar-right">
          <span className="vf-updated-label">
            {latestPageEventLabel}{' '}
            {latestPageEvent ? formatDateTime(latestPageEvent, timezone) : vi.common.emDash}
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
            <div className="vf-spark-card">
              <span className="vf-spark-title">{vi.monitoring.shallowSoilTitle}</span>
              <div className="vf-spark-value-row">
                <strong>{latestShallowSoil ? formatCommaNumber(latestShallowSoil.value, 3) : vi.common.emDash}</strong>
                <span>{vi.common.soilMoistureUnit}</span>
              </div>
              <Sparkline values={sparkValues(soil20Series)} />
              <span className="vf-spark-foot">
                {latestShallowSoil ? formatDateTime(latestShallowSoil.observedAt, timezone) : vi.monitoring.noReading}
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
            </section>

            <section className="vf-panel vf-sensor-panel">
              <div className="vf-panel-head">
                <h2>{vi.monitoring.sensorsTitle}</h2>
              </div>
              {sensorChannels.length === 0 ? (
                <StateNotice kind="empty" message={vi.monitoring.noChannels} />
              ) : (
                <div className="vf-sensor-list">
                  {[...sourceGroups.entries()].map(([sourceId, channels]) => {
                    const soil = channels.filter((channel) => channel.metric === 'soil_moisture')
                      .sort((a, b) => (a.depthFromM ?? 0) - (b.depthFromM ?? 0));
                    const climateMetrics = ['air_temperature', 'relative_humidity', 'wind_speed'];
                    const climate = channels.filter((channel) => climateMetrics.includes(channel.metric));
                    const rain = channels.find((channel) => channel.metric === 'rainfall_1h');
                    const leaf = channels.find((channel) => channel.metric === 'leaf_wetness_1h');
                    const latestForChannels = (items: SensorChannel[]) => validObs.find((item) =>
                      item.sourceId === sourceId && items.some((channel) => channel.id === item.sensorChannelId)
                    )?.observedAt ?? null;
                    return <div key={sourceId} className="vf-sensor-source-group">
                      {soil.map((channel) => <SensorOverviewRow key={channel.id}
                        label={`${vi.monitoring.soilSensorPrefix} ${depthLabel(channel)}`}
                        metricLabel={vi.monitoring.soilSensorMetric}
                        observedAt={latestForChannels([channel])} timezone={timezone} />)}
                      {climate.length > 0 && <SensorOverviewRow label={vi.monitoring.climateSensorTitle}
                        metricLabel={vi.monitoring.climateSensorMetrics}
                        observedAt={latestForChannels(climate)} timezone={timezone} />}
                      {rain && <SensorOverviewRow label={vi.monitoring.rainSensorTitle}
                        metricLabel={vi.monitoring.rainSensorMetric}
                        observedAt={latestForChannels([rain])} timezone={timezone} />}
                      {leaf && <SensorOverviewRow label={vi.monitoring.leafSensorTitle}
                        metricLabel={vi.monitoring.leafSensorMetric}
                        observedAt={latestForChannels([leaf])} timezone={timezone} />}
                      <div className="vf-sensor-source-note">{vi.monitoring.sourcePrefix} {sourceName(sourceId)}</div>
                    </div>;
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
          <details className="vf-panel vf-observation-log">
            <summary>{vi.monitoring.logTitle} <span className="vf-observation-log-count">({loggedObservations.length})</span></summary>
            <div className="vf-observation-log-body">
              <label className="vf-log-filter" htmlFor="observation-channel-filter">
                {vi.monitoring.logFilter}
                <select id="observation-channel-filter" className="vf-toolbar-select"
                  value={logChannelFilter}
                  onChange={(event) => { setLogChannelFilter(event.target.value); setLogPage(0); }}>
                  <option value="">{vi.monitoring.logAllChannels}</option>
                  {sensorChannels.map((channel) => (
                    <option key={channel.id} value={channel.id}>{channelLabel(channel)}</option>
                  ))}
                </select>
              </label>
              {pageObservations.length === 0 ? (
                <StateNotice kind="empty" message={vi.dataRisk.noObservations} />
              ) : (
                <div className="vf-table-wrap">
                  <table className="vf-table">
                    <thead><tr>
                      <th>{vi.dataRisk.observedAt}</th>
                      <th>{vi.monitoring.logMetric}</th>
                      <th>{vi.monitoring.logChannel}</th>
                      <th>{vi.dataRisk.valueCol}</th>
                      <th>{vi.monitoring.logSource}</th>
                      <th>{vi.monitoring.logMessageId}</th>
                    </tr></thead>
                    <tbody>{pageObservations.map((item) => {
                      const channel = sensorChannels.find((entry) => entry.id === item.sensorChannelId);
                      return <tr key={item.id}>
                        <td>{formatDateTime(item.observedAt, timezone)}</td>
                        <td>{formatMetricName(item.metric)}</td>
                        <td>{channel ? channelLabel(channel) : vi.common.emDash}</td>
                        <td>{formatCommaNumber(item.value, item.metric === 'soil_moisture' ? 3 : 1)} {item.unit}</td>
                        <td>{sourceName(item.sourceId)}</td>
                        <td>{item.messageId}</td>
                      </tr>;
                    })}</tbody>
                  </table>
                </div>
              )}
              {logPageCount > 1 && <div className="vf-log-pagination">
                <span>{vi.monitoring.logPage} {visibleLogPage + 1}/{logPageCount}</span>
                <button type="button" className="vf-btn vf-btn--secondary" disabled={visibleLogPage === 0}
                  onClick={() => setLogPage(visibleLogPage - 1)}>{vi.monitoring.logPrevious}</button>
                <button type="button" className="vf-btn vf-btn--secondary" disabled={visibleLogPage >= logPageCount - 1}
                  onClick={() => setLogPage(visibleLogPage + 1)}>{vi.monitoring.logNext}</button>
              </div>}
            </div>
          </details>
        </>
      )}

      {activeTab === 'forecast' && (
        <section className="vf-panel">
          <div className="vf-panel-head">
            <div>
              <h2>{vi.dataRisk.weatherTitle}</h2>
              <p className="vf-panel-sub">{vi.dataRisk.weatherSubtitle}</p>
            </div>
          </div>

          {!forecastPage || forecastPage.items.length === 0 ? (
            <StateNotice kind="empty" message={vi.dataRisk.noForecasts} />
          ) : (
            <>
              <div className="vf-forecast-highlights">
                <div><strong>{vi.monitoring.rainForecastLabel}</strong><span>{rainyHours.length > 0
                  ? `${formatShortDateTime(rainyHours[0].validAt, timezone)} ${vi.common.separator} ${rainyHours.length} ${vi.monitoring.forecastHours}`
                  : vi.monitoring.noForecastRain}</span></div>
                <div><strong>{vi.monitoring.peakWindLabel}</strong><span>{peakWind
                  ? `${formatCommaNumber(peakWind.value, 1)} km/h ${vi.common.separator} ${formatShortDateTime(peakWind.validAt, timezone)}`
                  : vi.common.emDash}</span></div>
              </div>
              {forecasts.length > 0 && <div className="vf-forecast-charts">
                <ForecastMetricChart forecasts={forecasts} metric="air_temperature"
                  title={vi.monitoring.tempTitle} unit={vi.monitoring.temperatureUnit} timezone={timezone} color="#176b47" />
                <ForecastMetricChart forecasts={forecasts} metric="relative_humidity"
                  title={vi.monitoring.humidityTitle} unit="%" timezone={timezone} color="#2563eb" />
                <ForecastMetricChart forecasts={forecasts} metric="precipitation"
                  title={vi.monitoring.rainForecastTitle} unit="mm" timezone={timezone} color="#4a86e8" bars />
                <ForecastMetricChart forecasts={forecasts} metric="wind_speed"
                  title={vi.monitoring.windForecastTitle} unit="km/h" timezone={timezone} color="#b26b22" />
              </div>}
              <h3 className="vf-forecast-table-title">{vi.dataRisk.forecastListTitle}</h3>
              <div className="vf-table-wrap">
              <table className="vf-table vf-table--clean vf-forecast-table">
                <thead>
                  <tr>
                    <th>{vi.dataRisk.validAt}</th>
                    <th>{vi.monitoring.tempTitle} ({vi.monitoring.temperatureUnit})</th>
                    <th>{vi.monitoring.humidityTitle} (%)</th>
                    <th>{vi.monitoring.rainForecastTitle} (mm)</th>
                    <th>{vi.monitoring.windForecastTitle} (km/h)</th>
                  </tr>
                </thead>
                <tbody>
                  {forecastPage?.items.map((item) => (
                    <tr key={item.validAt}>
                      <td>{formatDateTime(item.validAt, timezone)}</td>
                      <td>{item.temperature === null ? vi.common.emDash : formatCommaNumber(item.temperature, 1)}</td>
                      <td>{item.humidity === null ? vi.common.emDash : formatCommaNumber(item.humidity, 1)}</td>
                      <td>{item.precipitation === null ? vi.common.emDash : formatCommaNumber(item.precipitation, 1)}</td>
                      <td>{item.windSpeed === null ? vi.common.emDash : formatCommaNumber(item.windSpeed, 1)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            </>
          )}
          {forecastPage && forecastPage.totalPages > 0 && (
            <div className="vf-log-pagination">
              <span>{vi.monitoring.forecastHoursTotal} {forecastPage.totalItems}
                {' '}{vi.common.separator}{' '}{vi.monitoring.logPage} {forecastPage.page + 1}/{forecastPage.totalPages}</span>
              <button type="button" className="vf-btn vf-btn--secondary"
                disabled={forecastPageIndex === 0 || forecastsQuery.isFetching}
                onClick={() => setForecastPageIndex((page) => page - 1)}>{vi.monitoring.logPrevious}</button>
              <button type="button" className="vf-btn vf-btn--secondary"
                disabled={forecastPageIndex >= forecastPage.totalPages - 1 || forecastsQuery.isFetching}
                onClick={() => setForecastPageIndex((page) => page + 1)}>{vi.monitoring.logNext}</button>
            </div>
          )}
        </section>
      )}

      {activeTab === 'visual' && (
        <section className="vf-panel">
          {leafImages.length === 0 ? (
            <StateNotice kind="empty" message={vi.monitoring.noLeafImages} />
          ) : (
            <div className="vf-table-wrap">
              <table className="vf-table vf-table--clean">
                <thead>
                  <tr>
                    <th>{vi.monitoring.colCapturedAt}</th>
                    <th>{vi.monitoring.colCycle}</th>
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
                      <td>{(() => {
                        const cycle = cycles.find((item) => item.id === img.cycleId);
                        return cycle ? `${cycle.cultivar} ${vi.common.separator} ${vi.monitoring.plantedAt} ${formatShortDate(cycle.plantingDate, timezone)}`
                          : vi.common.emDash;
                      })()}</td>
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
