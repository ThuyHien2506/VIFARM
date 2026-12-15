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

export function fetchFarms(authorization: string): Promise<Farm[]> {
  return apiRequest<Farm[]>('/api/farms', authorization);
}

export function fetchZones(farmId: string, authorization: string): Promise<Zone[]> {
  return apiRequest<Zone[]>(`/api/farms/${farmId}/zones`, authorization);
}

export function fetchCycles(zoneId: string, authorization: string): Promise<CropCycle[]> {
  return apiRequest<CropCycle[]>(`/api/zones/${zoneId}/cycles`, authorization);
}
