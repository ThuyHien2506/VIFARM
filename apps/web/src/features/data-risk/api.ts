import { apiRequest, notifySessionExpired } from '../../shared/api/http';

export type SourceStatus = {
  sourceId: string;
  name: string;
  sourceType: string;
  status: string;
  lastObservedAt: string | null;
  lastValidReceivedAt: string | null;
  validCount24h: number;
  rejectedCount24h: number;
  lastRejectedAt: string | null;
  lastRejectReason: string | null;
};

export type Observation = {
  id: string;
  sourceId: string;
  zoneId: string;
  sensorChannelId: string | null;
  messageId: string;
  metric: string;
  value: number;
  unit: string;
  observedAt: string;
  receivedAt: string;
  qualityStatus: string;
};

export function fetchObservationVersion(zoneId: string, csrfToken: string): Promise<{ lastReceivedAt: string | null }> {
  return apiRequest<{ lastReceivedAt: string | null }>(
    `/api/zones/${zoneId}/observations/version`, csrfToken
  );
}

export type SensorChannel = {
  id: string;
  sourceId: string;
  channelKey: string;
  metric: string;
  unit: string;
  installationDepthM: number | null;
  depthFromM: number | null;
  depthToM: number | null;
  status: string;
};

export function fetchSensorChannels(zoneId: string, csrfToken: string): Promise<SensorChannel[]> {
  return apiRequest<SensorChannel[]>(`/api/zones/${zoneId}/sensor-channels`, csrfToken);
}

export async function fetchLeafImageFile(imageId: string): Promise<Blob | null> {
  const response = await fetch(`/api/leaf-images/${imageId}/file`, {
    credentials: 'same-origin',
  });
  notifySessionExpired(`/api/leaf-images/${imageId}/file`, response.status);
  if (response.status === 404) return null;
  if (!response.ok) throw new Error(`Image retrieval failed: ${response.status}`);
  return response.blob();
}

export type LeafImageObservation = {
  id: string;
  cycleId: string;
  fileUri: string;
  capturedAt: string;
  uploadedAt: string;
  processingStatus: 'PENDING' | 'SUCCEEDED' | 'FAILED';
  modelVersion: string | null;
  predictedClass: string | null;
  confidence: number | null;
  inferredAt: string | null;
};

export type WeatherForecast = {
  id: string;
  sourceId: string;
  metric: string;
  value: number;
  unit: string;
  issuedAt: string;
  validAt: string;
  qualityStatus: string;
};

export type WeatherForecastPage = {
  items: WeatherForecast[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  latestIssuedAt: string | null;
};

export type HourlyWeatherForecast = {
  validAt: string;
  temperature: number | null;
  humidity: number | null;
  precipitation: number | null;
  windSpeed: number | null;
};

export type HourlyWeatherForecastPage = {
  items: HourlyWeatherForecast[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  latestIssuedAt: string | null;
};

export type WeatherSyncResult = {
  sourceId: string;
  issuedAt: string;
  savedCount: number;
};

export type RiskAssessment = {
  id: string;
  cycleId: string;
  damageVersionId: string | null;
  hazardType: string;
  status: 'SUCCEEDED' | 'INSUFFICIENT_DATA' | 'FAILED';
  assessedAt: string;
  hazardScore: number | null;
  impactScore: number | null;
  riskScore: number | null;
  riskLevel: 'LOW' | 'MEDIUM' | 'HIGH' | null;
  missingReasons: string[];
  evidence: Record<string, unknown>;
  inputs: Array<Record<string, unknown>>;
  parameters: Record<string, unknown>;
  configVersion: string;
};

export function fetchRiskAssessment(assessmentId: string, csrfToken: string): Promise<RiskAssessment> {
  return apiRequest<RiskAssessment>(`/api/assessments/${assessmentId}`, csrfToken);
}

export type FarmRiskSummary = {
  counts: {
    high: number;
    medium: number;
    low: number;
    insufficient: number;
  };
  lastAssessedAt: string | null;
  matrix: Array<{
    zoneId: string;
    zoneName: string;
    hazardType: string;
    hazardScore: number | null;
    impactScore: number | null;
    riskScore: number | null;
    riskLevel: 'LOW' | 'MEDIUM' | 'HIGH' | null;
    status: 'SUCCEEDED' | 'INSUFFICIENT_DATA' | 'FAILED';
    assessedAt: string;
    missingReasons: string[];
  }>;
  dailyTrend: Array<{
    date: string;
    high: number;
    medium: number;
    low: number;
    insufficient: number;
  }>;
  hazardDays: Array<{
    hazardType: string;
    mediumOrHighDays: number;
    totalDays: number;
  }>;
  dailyMatrix: Array<{
    hazardType: string;
    date: string;
    level: 'HIGH' | 'MEDIUM' | 'LOW' | 'INSUFFICIENT_DATA';
  }>;
  recentAssessments: Array<{
    id: string;
    cycleId: string;
    zoneId: string;
    zoneName: string;
    hazardType: string;
    hazardScore: number | null;
    impactScore: number | null;
    riskScore: number | null;
    riskLevel: 'LOW' | 'MEDIUM' | 'HIGH' | null;
    status: 'SUCCEEDED' | 'INSUFFICIENT_DATA' | 'FAILED';
    evidenceSource: string;
    assessedAt: string;
    missingReasons: string[];
    evidence: Record<string, unknown>;
  }>;
};

export function fetchSourcesStatus(farmId: string, csrfToken: string): Promise<SourceStatus[]> {
  return apiRequest<SourceStatus[]>(`/api/farms/${farmId}/sources/status`, csrfToken);
}

export function fetchObservations(
  zoneId: string,
  csrfToken: string,
  options?: string | { metric?: string; from?: string; to?: string; limit?: number }
): Promise<Observation[]> {
  const params = new URLSearchParams();
  if (typeof options === 'string') {
    if (options) params.set('metric', options);
  } else {
    if (options?.metric) params.set('metric', options.metric);
    if (options?.from) params.set('from', options.from);
    if (options?.to) params.set('to', options.to);
    if (options?.limit) params.set('limit', String(options.limit));
  }
  const query = params.toString();
  return apiRequest<Observation[]>(
    `/api/zones/${zoneId}/observations${query ? `?${query}` : ''}`,
    csrfToken
  );
}

export function fetchLeafImages(
  zoneId: string,
  csrfToken: string,
  options?: { from?: string; to?: string }
): Promise<LeafImageObservation[]> {
  const params = new URLSearchParams();
  if (options?.from) params.set('from', options.from);
  if (options?.to) params.set('to', options.to);
  const query = params.toString();
  return apiRequest<LeafImageObservation[]>(
    `/api/zones/${zoneId}/leaf-images${query ? `?${query}` : ''}`,
    csrfToken
  );
}

export async function analyzeLeafImage(
  cycleId: string,
  file: File,
  csrfToken: string
): Promise<LeafImageObservation> {
  const formData = new FormData();
  formData.append('file', file);
  const response = await fetch(`/api/cycles/${cycleId}/leaf-images/analyze`, {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'X-CSRF-TOKEN': csrfToken },
    body: formData,
  });
  notifySessionExpired(`/api/cycles/${cycleId}/leaf-images/analyze`, response.status);
  if (!response.ok) {
    throw new Error(`Analyze failed: ${response.status}`);
  }
  return (await response.json()) as LeafImageObservation;
}

export function runHazardAssessment(
  cycleId: string,
  hazardType: string,
  asOfIso: string,
  csrfToken: string
): Promise<RiskAssessment> {
  return apiRequest<RiskAssessment>(`/api/cycles/${cycleId}/assessments`, csrfToken, {
    method: 'POST',
    body: JSON.stringify({ asOf: asOfIso, hazardType }),
  });
}

export type AssessAllResponse = {
  asOf: string;
  results: Array<{
    cycleId: string;
    zoneId: string;
    hazardType: string;
    status: 'SUCCEEDED' | 'INSUFFICIENT_DATA' | 'FAILED';
    assessment: RiskAssessment | null;
  }>;
};

export function runAllRiskAssessments(
  farmId: string,
  zoneId: string | null,
  csrfToken: string
): Promise<AssessAllResponse> {
  return apiRequest<AssessAllResponse>(`/api/farms/${farmId}/assessments/run-all`, csrfToken, {
    method: 'POST',
    body: JSON.stringify({ zoneId }),
  });
}

export function fetchWeather(
  zoneId: string,
  csrfToken: string,
  options?: string | { metric?: string; from?: string; to?: string }
): Promise<WeatherForecast[]> {
  const params = new URLSearchParams();
  if (typeof options === 'string') {
    if (options) params.set('metric', options);
  } else {
    if (options?.metric) params.set('metric', options.metric);
    if (options?.from) params.set('from', options.from);
    if (options?.to) params.set('to', options.to);
  }
  const query = params.toString();
  return apiRequest<WeatherForecast[]>(
    `/api/zones/${zoneId}/weather${query ? `?${query}` : ''}`,
    csrfToken
  );
}

export function fetchWeatherPage(
  zoneId: string,
  csrfToken: string,
  options: { metric?: string; from: string; to: string; page: number; size: number }
): Promise<WeatherForecastPage> {
  const params = new URLSearchParams({
    from: options.from,
    to: options.to,
    page: String(options.page),
    size: String(options.size),
  });
  if (options.metric) params.set('metric', options.metric);
  return apiRequest<WeatherForecastPage>(
    `/api/zones/${zoneId}/weather/page?${params}`, csrfToken
  );
}

export function fetchHourlyWeatherPage(
  zoneId: string,
  csrfToken: string,
  options: { from: string; to: string; page: number; size: number }
): Promise<HourlyWeatherForecastPage> {
  const params = new URLSearchParams({
    from: options.from,
    to: options.to,
    page: String(options.page),
    size: String(options.size),
  });
  return apiRequest<HourlyWeatherForecastPage>(
    `/api/zones/${zoneId}/weather/hourly/page?${params}`, csrfToken
  );
}

export function syncWeather(zoneId: string, csrfToken: string): Promise<WeatherSyncResult> {
  return apiRequest<WeatherSyncResult>(`/api/zones/${zoneId}/weather/sync`, csrfToken, {
    method: 'POST',
  });
}

export function fetchFarmRiskSummary(
  farmId: string,
  csrfToken: string,
  options?: { zoneId?: string; hazardType?: string; days?: number | null }
): Promise<FarmRiskSummary> {
  const params = new URLSearchParams();
  if (options?.zoneId) params.set('zoneId', options.zoneId);
  if (options?.hazardType) params.set('hazardType', options.hazardType);
  if (options?.days) params.set('days', String(options.days));
  const query = params.toString();
  return apiRequest<FarmRiskSummary>(
    `/api/farms/${farmId}/risk-summary${query ? `?${query}` : ''}`,
    csrfToken
  );
}

export type FarmOverview = {
  zones: Array<{
    zoneId: string;
    zoneName: string;
    cycleId: string | null;
    cultivar: string | null;
    plantingDate: string | null;
    currentStage: string | null;
    cycleStatus: string | null;
  }>;
  resources: {
    activeWorkers: number;
    totalWorkers: number;
    readyEquipment: number;
    totalEquipment: number;
    availableMaterials: number;
    totalMaterials: number;
    availableWaterLiters: number;
    capacityWaterLiters: number;
  };
  taskProgress: {
    completed: number;
    inProgress: number;
    overdue: number;
    pending: number;
  };
  pendingProposals: number;
  pendingProposalTitles: string[];
  maintenanceEquipment: Array<{
    name: string;
    unavailableCount: number;
    totalCount: number;
  }>;
  blockedTasks: Array<{
    title: string;
    reason: string;
    status: string;
  }>;
};

export function fetchFarmOverview(farmId: string, csrfToken: string): Promise<FarmOverview> {
  return apiRequest<FarmOverview>(`/api/farms/${farmId}/overview`, csrfToken);
}

export function updateCycleStage(
  cycleId: string,
  stage: string,
  csrfToken: string
): Promise<{ id: string; currentStage: string }> {
  return apiRequest<{ id: string; currentStage: string }>(
    `/api/cycles/${cycleId}/stage`,
    csrfToken,
    {
      method: 'PATCH',
      body: JSON.stringify({ stage }),
    }
  );
}

export function createZoneCycle(
  zoneId: string,
  cultivar: string,
  plantingDate: string,
  csrfToken: string
): Promise<{ id: string }> {
  return apiRequest<{ id: string }>(`/api/zones/${zoneId}/cycles`, csrfToken, {
    method: 'POST',
    body: JSON.stringify({ cultivar, plantingDate }),
  });
}

export function fetchAssessments(
  cycleId: string,
  csrfToken: string
): Promise<RiskAssessment[]> {
  return apiRequest<RiskAssessment[]>(`/api/cycles/${cycleId}/assessments`, csrfToken);
}

export function runHeatStressAssessment(
  cycleId: string,
  asOfIso: string,
  csrfToken: string
): Promise<RiskAssessment> {
  return apiRequest<RiskAssessment>(`/api/cycles/${cycleId}/assessments`, csrfToken, {
    method: 'POST',
    body: JSON.stringify({ asOf: asOfIso, hazardType: 'HEAT_STRESS' }),
  });
}
