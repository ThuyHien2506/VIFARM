import { useCallback, useEffect, useMemo, useState } from 'react';
import { StateNotice } from '../../shared/components/StateNotice';
import {
  type CropCycle,
  type Farm,
  type Zone,
  fetchCycles,
  fetchFarms,
  fetchZones,
} from '../farm-context/api';
import { FarmContextBar } from '../farm-context/FarmContextBar';
import {
  type Observation,
  type RiskAssessment,
  type SourceStatus,
  type WeatherForecast,
  fetchAssessments,
  fetchObservations,
  fetchSourcesStatus,
  fetchWeather,
  runHeatStressAssessment,
  syncWeather,
} from './api';
import { ObservationsTab } from './ObservationsTab';
import { RiskTab } from './RiskTab';
import { WeatherTab } from './WeatherTab';
import vi from '../../locales/vi.json';

type TabId = 'risk' | 'observations' | 'weather';

type DataRiskPageProps = {
  authorization: string;
};

function currentLocalDateTimeInput(): string {
  const now = new Date();
  const offsetMinutes = now.getTimezoneOffset();
  const local = new Date(now.getTime() - offsetMinutes * 60_000);
  return local.toISOString().slice(0, 16);
}

function toIsoStringOrNow(localValue: string): string {
  if (!localValue) {
    return new Date().toISOString();
  }
  const parsed = new Date(localValue);
  return Number.isNaN(parsed.getTime()) ? new Date().toISOString() : parsed.toISOString();
}

export function DataRiskPage({ authorization }: DataRiskPageProps) {
  const [farms, setFarms] = useState<Farm[]>([]);
  const [zones, setZones] = useState<Zone[]>([]);
  const [cycles, setCycles] = useState<CropCycle[]>([]);

  const [farmId, setFarmId] = useState('');
  const [zoneId, setZoneId] = useState('');
  const [cycleId, setCycleId] = useState('');
  const [asOfLocal, setAsOfLocal] = useState(currentLocalDateTimeInput);

  const [activeTab, setActiveTab] = useState<TabId>('risk');
  const [obsMetricFilter, setObsMetricFilter] = useState('');
  const [weatherMetricFilter, setWeatherMetricFilter] = useState('');

  const [sources, setSources] = useState<SourceStatus[]>([]);
  const [observations, setObservations] = useState<Observation[]>([]);
  const [forecasts, setForecasts] = useState<WeatherForecast[]>([]);
  const [assessments, setAssessments] = useState<RiskAssessment[]>([]);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [runningAssessment, setRunningAssessment] = useState(false);
  const [syncingWeather, setSyncingWeather] = useState(false);

  const selectedFarm = useMemo(
    () => farms.find((item) => item.id === farmId) ?? null,
    [farms, farmId]
  );
  const timezone = selectedFarm?.timezone ?? 'Asia/Ho_Chi_Minh';

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    fetchFarms(authorization)
      .then((list) => {
        if (!active) return;
        setFarms(list);
        setFarmId(list[0]?.id ?? '');
      })
      .catch(() => {
        if (active) setError(vi.dataRisk.loadError);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [authorization]);

  useEffect(() => {
    if (!farmId) {
      setZones([]);
      setZoneId('');
      setSources([]);
      return;
    }
    let active = true;
    Promise.all([
      fetchZones(farmId, authorization),
      fetchSourcesStatus(farmId, authorization),
    ])
      .then(([zoneList, sourceList]) => {
        if (!active) return;
        setZones(zoneList);
        setZoneId(zoneList[0]?.id ?? '');
        setSources(sourceList);
      })
      .catch(() => {
        if (active) setError(vi.dataRisk.loadError);
      });
    return () => {
      active = false;
    };
  }, [farmId, authorization]);

  useEffect(() => {
    if (!zoneId) {
      setCycles([]);
      setCycleId('');
      setObservations([]);
      setForecasts([]);
      return;
    }
    let active = true;
    fetchCycles(zoneId, authorization)
      .then((cycleList) => {
        if (!active) return;
        setCycles(cycleList);
        setCycleId(cycleList[0]?.id ?? '');
      })
      .catch(() => {
        if (active) setError(vi.dataRisk.loadError);
      });
    return () => {
      active = false;
    };
  }, [zoneId, authorization]);

  const loadObservations = useCallback(async () => {
    if (!zoneId) return;
    const data = await fetchObservations(zoneId, authorization, obsMetricFilter || undefined);
    setObservations(data);
  }, [zoneId, authorization, obsMetricFilter]);

  const loadWeather = useCallback(async () => {
    if (!zoneId) return;
    const data = await fetchWeather(zoneId, authorization, weatherMetricFilter || undefined);
    setForecasts(data);
  }, [zoneId, authorization, weatherMetricFilter]);

  const loadAssessments = useCallback(async () => {
    if (!cycleId) {
      setAssessments([]);
      return;
    }
    const data = await fetchAssessments(cycleId, authorization);
    setAssessments(data);
  }, [cycleId, authorization]);

  useEffect(() => {
    if (!zoneId) return;
    loadObservations().catch(() => setError(vi.dataRisk.loadError));
  }, [zoneId, loadObservations]);

  useEffect(() => {
    if (!zoneId) return;
    loadWeather().catch(() => setError(vi.dataRisk.loadError));
  }, [zoneId, loadWeather]);

  useEffect(() => {
    loadAssessments().catch(() => setError(vi.dataRisk.loadError));
  }, [loadAssessments]);

  async function handleRunAssessment() {
    if (!cycleId || runningAssessment) return;
    setError('');
    setRunningAssessment(true);
    try {
      await runHeatStressAssessment(cycleId, toIsoStringOrNow(asOfLocal), authorization);
      await loadAssessments();
    } catch {
      setError(vi.dataRisk.actionError);
    } finally {
      setRunningAssessment(false);
    }
  }

  async function handleSyncWeather() {
    if (!zoneId || syncingWeather) return;
    setError('');
    setSyncingWeather(true);
    try {
      await syncWeather(zoneId, authorization);
      await loadWeather();
    } catch {
      setError(vi.dataRisk.actionError);
    } finally {
      setSyncingWeather(false);
    }
  }

  return (
    <div className="vf-stack">
      <FarmContextBar
        farms={farms}
        zones={zones}
        cycles={cycles}
        farmId={farmId}
        zoneId={zoneId}
        cycleId={cycleId}
        asOfLocal={asOfLocal}
        onFarmChange={(id) => {
          setError('');
          setFarmId(id);
        }}
        onZoneChange={(id) => {
          setError('');
          setZoneId(id);
        }}
        onCycleChange={(id) => {
          setError('');
          setCycleId(id);
        }}
        onAsOfChange={setAsOfLocal}
      />

      {loading && <StateNotice kind="loading" message={vi.common.loading} />}
      {error && <StateNotice kind="error" message={error} />}

      <div className="vf-tabs" role="tablist" aria-label={vi.dataRisk.tabsAria}>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'risk'}
          className={`vf-tab ${activeTab === 'risk' ? 'is-active' : ''}`}
          onClick={() => setActiveTab('risk')}
        >
          {vi.dataRisk.tabRisk}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'observations'}
          className={`vf-tab ${activeTab === 'observations' ? 'is-active' : ''}`}
          onClick={() => setActiveTab('observations')}
        >
          {vi.dataRisk.tabObservations}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'weather'}
          className={`vf-tab ${activeTab === 'weather' ? 'is-active' : ''}`}
          onClick={() => setActiveTab('weather')}
        >
          {vi.dataRisk.tabWeather}
        </button>
      </div>

      {activeTab === 'risk' && (
        <RiskTab
          assessments={assessments}
          timezone={timezone}
          hasCycle={Boolean(cycleId)}
          running={runningAssessment}
          onRunAssessment={handleRunAssessment}
        />
      )}
      {activeTab === 'observations' && (
        <ObservationsTab
          sources={sources}
          observations={observations}
          metricFilter={obsMetricFilter}
          timezone={timezone}
          onMetricFilterChange={setObsMetricFilter}
        />
      )}
      {activeTab === 'weather' && (
        <WeatherTab
          forecasts={forecasts}
          metricFilter={weatherMetricFilter}
          timezone={timezone}
          hasZone={Boolean(zoneId)}
          syncing={syncingWeather}
          onMetricFilterChange={setWeatherMetricFilter}
          onSyncWeather={handleSyncWeather}
        />
      )}
    </div>
  );
}
