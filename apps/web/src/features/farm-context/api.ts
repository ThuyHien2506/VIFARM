import { apiRequest } from '../../shared/api/http';

export type Farm = {
  id: string;
  name: string;
  location: string | null;
  timezone: string;
  status: string;
};

export type Zone = {
  id: string;
  name: string;
  area: number;
  status: string;
};

export type CropCycle = {
  id: string;
  cultivar: string;
  plantingDate: string;
  currentStage: string;
  status: string;
};

export function fetchFarms(csrfToken: string): Promise<Farm[]> {
  return apiRequest<Farm[]>('/api/farms', csrfToken);
}

export function fetchZones(farmId: string, csrfToken: string): Promise<Zone[]> {
  return apiRequest<Zone[]>(`/api/farms/${farmId}/zones`, csrfToken);
}

export function fetchCycles(zoneId: string, csrfToken: string): Promise<CropCycle[]> {
  return apiRequest<CropCycle[]>(`/api/zones/${zoneId}/cycles`, csrfToken);
}
