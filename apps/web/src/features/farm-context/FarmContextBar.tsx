import { FormField } from '../../shared/components/FormField';
import { SelectField } from '../../shared/components/SelectField';
import { formatStageName } from '../../shared/utils/format';
import type { CropCycle, Farm, Zone } from './api';
import vi from '../../locales/vi.json';

type FarmContextBarProps = {
  farms: Farm[];
  zones: Zone[];
  cycles: CropCycle[];
  farmId: string;
  zoneId: string;
  cycleId: string;
  asOfLocal: string;
  onFarmChange: (farmId: string) => void;
  onZoneChange: (zoneId: string) => void;
  onCycleChange: (cycleId: string) => void;
  onAsOfChange: (asOfLocal: string) => void;
};

export function FarmContextBar({
  farms,
  zones,
  cycles,
  farmId,
  zoneId,
  cycleId,
  asOfLocal,
  onFarmChange,
  onZoneChange,
  onCycleChange,
  onAsOfChange,
}: FarmContextBarProps) {
  return (
    <section className="vf-card vf-context-bar" aria-label={vi.context.ariaLabel}>
      <SelectField
        id="ctx-farm"
        label={vi.context.farm}
        value={farmId}
        onChange={(e) => onFarmChange(e.target.value)}
        placeholder={farms.length === 0 ? vi.context.noFarms : undefined}
        options={farms.map((farm) => ({ value: farm.id, label: farm.name }))}
      />

      <SelectField
        id="ctx-zone"
        label={vi.context.zone}
        value={zoneId}
        disabled={zones.length === 0}
        onChange={(e) => onZoneChange(e.target.value)}
        placeholder={zones.length === 0 ? vi.context.noZones : undefined}
        options={zones.map((zone) => ({
          value: zone.id,
          label: `${zone.name} (${zone.area} ${vi.common.areaUnit})`,
        }))}
      />

      <SelectField
        id="ctx-cycle"
        label={vi.context.cycle}
        value={cycleId}
        disabled={cycles.length === 0}
        onChange={(e) => onCycleChange(e.target.value)}
        placeholder={cycles.length === 0 ? vi.context.noCycles : undefined}
        options={cycles.map((cycle) => ({
          value: cycle.id,
          label: `${cycle.cultivar} ${vi.common.separator} ${formatStageName(cycle.currentStage)}`,
        }))}
      />

      <FormField
        id="ctx-as-of"
        label={vi.context.asOf}
        type="datetime-local"
        value={asOfLocal}
        onChange={(e) => onAsOfChange(e.target.value)}
      />
    </section>
  );
}
