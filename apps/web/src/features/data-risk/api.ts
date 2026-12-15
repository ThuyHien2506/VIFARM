import { apiRequest } from '../../shared/api/http';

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
  messageId: string;
  metric: string;
  value: number;
  unit: string;
  observedAt: string;
  receivedAt: string;
  qualityStatus: string;
};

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
  configVersion: string;
};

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

export function fetchSourcesStatus(farmId: string, authorization: string): Promise<SourceStatus[]> {
  return apiRequest<SourceStatus[]>(`/api/farms/${farmId}/sources/status`, authorization);
}

export function fetchObservations(
  zoneId: string,
  authorization: string,
  options?: string | { metric?: string; from?: string; to?: string }
): Promise<Observation[]> {
  const params = new URLSearchParams();
  if (typeof options === 'string') {
    if (options) params.set('metric', options);
  } else {
    if (options?.metric) params.set('metric', options.metric);
    if (options?.from) params.set('from', options.from);
    if (options?.to) params.set('to', options.to);
  }
  const query = params.toString();
  return apiRequest<Observation[]>(
    `/api/zones/${zoneId}/observations${query ? `?${query}` : ''}`,
    authorization
  );
}

export function fetchLeafImages(
  zoneId: string,
  authorization: string,
  options?: { from?: string; to?: string }
): Promise<LeafImageObservation[]> {
  const params = new URLSearchParams();
  if (options?.from) params.set('from', options.from);
  if (options?.to) params.set('to', options.to);
  const query = params.toString();
  return apiRequest<LeafImageObservation[]>(
    `/api/zones/${zoneId}/leaf-images${query ? `?${query}` : ''}`,
    authorization
  );
}

export async function analyzeLeafImage(
  cycleId: string,
  file: File,
  authorization: string
): Promise<LeafImageObservation> {
  const formData = new FormData();
  formData.append('file', file);
  const response = await fetch(`/api/cycles/${cycleId}/leaf-images/analyze`, {
    method: 'POST',
    headers: { Authorization: authorization },
    body: formData,
  });
  if (!response.ok) {
    throw new Error(`Analyze failed: ${response.status}`);
  }
  return (await response.json()) as LeafImageObservation;
}

export function runHazardAssessment(
  cycleId: string,
  hazardType: string,
  asOfIso: string,
  authorization: string
): Promise<RiskAssessment> {
  return apiRequest<RiskAssessment>(`/api/cycles/${cycleId}/assessments`, authorization, {
    method: 'POST',
    body: JSON.stringify({ asOf: asOfIso, hazardType }),
  });
}

export function fetchWeather(
  zoneId: string,
  authorization: string,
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
    authorization
  );
}

export function syncWeather(zoneId: string, authorization: string): Promise<WeatherSyncResult> {
  return apiRequest<WeatherSyncResult>(`/api/zones/${zoneId}/weather/sync`, authorization, {
    method: 'POST',
  });
}

export function fetchFarmRiskSummary(
  farmId: string,
  authorization: string,
  options?: { zoneId?: string; hazardType?: string; days?: number | null }
): Promise<FarmRiskSummary> {
  const params = new URLSearchParams();
  if (options?.zoneId) params.set('zoneId', options.zoneId);
  if (options?.hazardType) params.set('hazardType', options.hazardType);
  if (options?.days) params.set('days', String(options.days));
  const query = params.toString();
  return apiRequest<FarmRiskSummary>(
    `/api/farms/${farmId}/risk-summary${query ? `?${query}` : ''}`,
    authorization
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

export function fetchFarmOverview(farmId: string, authorization: string): Promise<FarmOverview> {
  return apiRequest<FarmOverview>(`/api/farms/${farmId}/overview`, authorization);
}

export function updateCycleStage(
  cycleId: string,
  stage: string,
  authorization: string
): Promise<{ id: string; currentStage: string }> {
  return apiRequest<{ id: string; currentStage: string }>(
    `/api/cycles/${cycleId}/stage`,
    authorization,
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
  authorization: string
): Promise<{ id: string }> {
  return apiRequest<{ id: string }>(`/api/zones/${zoneId}/cycles`, authorization, {
    method: 'POST',
    body: JSON.stringify({ cultivar, plantingDate }),
  });
}

export function fetchAssessments(
  cycleId: string,
  authorization: string
): Promise<RiskAssessment[]> {
  return apiRequest<RiskAssessment[]>(`/api/cycles/${cycleId}/assessments`, authorization);
}

export function runHeatStressAssessment(
  cycleId: string,
  asOfIso: string,
  authorization: string
): Promise<RiskAssessment> {
  return apiRequest<RiskAssessment>(`/api/cycles/${cycleId}/assessments`, authorization, {
    method: 'POST',
    body: JSON.stringify({ asOf: asOfIso, hazardType: 'HEAT_STRESS' }),
  });
}
