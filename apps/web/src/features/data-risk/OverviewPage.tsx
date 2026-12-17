import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import vi from '../../locales/vi.json';
import { Button } from '../../shared/components/Button';
import { FormField } from '../../shared/components/FormField';
import { StateNotice } from '../../shared/components/StateNotice';
import {
  formatHazardType,
  formatRiskLevel,
  formatShortDate,
  formatStageName,
} from '../../shared/utils/format';
import {
  type FarmOverview,
  type FarmRiskSummary,
  type SourceStatus,
  createZoneCycle,
  fetchFarmOverview,
  fetchFarmRiskSummary,
  fetchSourcesStatus,
  updateCycleStage,
} from './api';

type OverviewPageProps = {
  csrfToken: string;
  farmId: string;
  timezone: string;
  onNavigate: (navId: 'risk' | 'observations') => void;
};

const STAGE_ORDER = ['INITIAL', 'DEVELOPMENT', 'MID_SEASON', 'LATE_SEASON'];

function nextStageOf(current: string | null): string | null {
  if (!current) return 'INITIAL';
  const idx = STAGE_ORDER.indexOf(current);
  if (idx < 0 || idx >= STAGE_ORDER.length - 1) return null;
  return STAGE_ORDER[idx + 1] ?? null;
}

function stageStepIndex(stage: string | null): number {
  if (!stage) return 0;
  const idx = STAGE_ORDER.indexOf(stage);
  return idx >= 0 ? idx + 1 : 1;
}

export function OverviewPage({
  csrfToken,
  farmId,
  timezone,
  onNavigate,
}: OverviewPageProps) {
  const queryClient = useQueryClient();
  const [actionError, setActionError] = useState('');

  const [stageModal, setStageModal] = useState<{
    cycleId: string;
    zoneName: string;
    currentStage: string;
    nextStage: string;
  } | null>(null);
  const [cycleModal, setCycleModal] = useState<{
    zoneId: string;
    zoneName: string;
    cultivar: string;
    plantingDate: string;
  } | null>(null);
  const [saving, setSaving] = useState(false);

  const overviewQuery = useQuery({
    queryKey: ['farms', farmId, 'overview', csrfToken],
    queryFn: () => fetchFarmOverview(farmId, csrfToken),
    enabled: Boolean(farmId),
    refetchInterval: 60_000,
  });
  const riskSummaryQuery = useQuery({
    queryKey: ['farms', farmId, 'risk-summary', '', '', 7, csrfToken],
    queryFn: () => fetchFarmRiskSummary(farmId, csrfToken, { days: 7 }),
    enabled: Boolean(farmId),
    refetchInterval: 60_000,
  });
  const sourcesQuery = useQuery({
    queryKey: ['farms', farmId, 'sources', csrfToken],
    queryFn: () => fetchSourcesStatus(farmId, csrfToken),
    enabled: Boolean(farmId),
    refetchInterval: 60_000,
  });
  const overview: FarmOverview | null = overviewQuery.data ?? null;
  const riskSummary: FarmRiskSummary | null = riskSummaryQuery.data ?? null;
  const sources: SourceStatus[] = sourcesQuery.data ?? [];
  const loading = Boolean(farmId) && (overviewQuery.isPending || riskSummaryQuery.isPending || sourcesQuery.isPending);
  const error = actionError || ([overviewQuery, riskSummaryQuery, sourcesQuery].some((query) => query.isError)
    ? vi.dataRisk.loadError : '');

  const refreshFarm = () => queryClient.invalidateQueries({ queryKey: ['farms', farmId] });

  const handleSaveStage = async () => {
    if (!stageModal) return;
    setSaving(true);
    setActionError('');
    try {
      await updateCycleStage(stageModal.cycleId, stageModal.nextStage, csrfToken);
      setStageModal(null);
      await refreshFarm();
    } catch {
      setActionError(vi.dataRisk.actionError);
    } finally {
      setSaving(false);
    }
  };

  const handleCreateCycle = async () => {
    if (!cycleModal?.cultivar.trim()) return;
    setSaving(true);
    setActionError('');
    try {
      await createZoneCycle(
        cycleModal.zoneId,
        cycleModal.cultivar.trim(),
        cycleModal.plantingDate,
        csrfToken
      );
      setCycleModal(null);
      await refreshFarm();
    } catch {
      setActionError(vi.dataRisk.actionError);
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return <StateNotice kind="loading" message={vi.common.loading} />;
  }
  if (error) {
    return <StateNotice kind="error" message={error} />;
  }
  if (!overview) {
    return <StateNotice kind="empty" message={vi.context.noFarms} />;
  }

  const res = overview.resources;
  const tp = overview.taskProgress;
  const totalTasks = tp.completed + tp.inProgress + tp.overdue + tp.pending;
  const offlineCount = sources.filter((s) => s.status !== 'ACTIVE' || s.validCount24h === 0).length;
  const maintEquipmentCount = Math.max(0, res.totalEquipment - res.readyEquipment);
  const hasAttention =
    overview.blockedTasks.length > 0 ||
    overview.pendingProposals > 0 ||
    offlineCount > 0;

  const pct = (part: number, total: number) =>
    total > 0 ? Math.min(100, Math.round((part / total) * 100)) : 0;

  return (
    <div className="vf-overview-grid">
      <div className="vf-overview-main">
        <section className="vf-panel">
          <div className="vf-panel-head">
            <h2>{vi.overview.zonesTitle}</h2>
          </div>

          <div className="vf-ov-zone-head">
            <span>{vi.overview.colZone}</span>
            <span>{vi.overview.colStage}</span>
            <span>{vi.overview.colRisk}</span>
            <span />
          </div>

          {overview.zones.length === 0 ? (
            <StateNotice kind="empty" message={vi.context.noZones} />
          ) : (
            <div className="vf-ov-zone-list">
              {overview.zones.map((z) => {
                const activeSteps = stageStepIndex(z.currentStage);
                const topRisk = riskSummary?.matrix
                  .filter((m) => m.zoneId === z.zoneId && m.status === 'SUCCEEDED' && m.riskLevel)
                  .sort((a, b) => (b.riskScore ?? 0) - (a.riskScore ?? 0))[0];

                const riskCls =
                  topRisk?.riskLevel === 'HIGH'
                    ? 'is-high'
                    : topRisk?.riskLevel === 'MEDIUM'
                      ? 'is-medium'
                      : topRisk?.riskLevel === 'LOW'
                        ? 'is-low'
                        : 'is-insufficient';

                return (
                  <div key={z.zoneId} className="vf-ov-zone-row">
                    <strong className="vf-ov-zone-name">{z.zoneName}</strong>

                    <div className="vf-ov-stage">
                      <div className="vf-stage-segments" aria-hidden="true">
                        {[1, 2, 3, 4, 5].map((step) => (
                          <span
                            key={step}
                            className={`vf-stage-seg ${step <= activeSteps ? 'is-filled' : ''}`}
                          />
                        ))}
                      </div>
                      <span className="vf-ov-stage-text">
                        {z.cycleId && z.currentStage
                          ? `${formatStageName(z.currentStage)} ${vi.common.separator} ${vi.overview.plantedPrefix} ${
                              z.plantingDate ? formatShortDate(z.plantingDate, timezone) : vi.common.emDash
                            }`
                          : vi.overview.noCycle}
                      </span>
                    </div>

                    <div className="vf-ov-risk">
                      {topRisk ? (
                        <span className={`vf-risk-bars ${riskCls}`}>
                          <span className="vf-bars-icon" aria-hidden="true">
                            <span className="bar b1" />
                            <span className="bar b2" />
                            <span className="bar b3" />
                          </span>
                          <span className="vf-risk-label">
                            {formatHazardType(topRisk.hazardType)} {vi.common.separator}{' '}
                            {formatRiskLevel(topRisk.riskLevel)}
                          </span>
                        </span>
                      ) : (
                        <span className="vf-muted-text">{vi.common.emDash}</span>
                      )}
                    </div>

                    <div className="vf-ov-action">
                      {z.cycleId && z.cycleStatus === 'ACTIVE' ? (
                        (() => {
                          const next = nextStageOf(z.currentStage);
                          return next ? (
                            <button
                              type="button"
                              className="vf-link-btn"
                              onClick={() =>
                                setStageModal({
                                  cycleId: z.cycleId ?? '',
                                  zoneName: z.zoneName,
                                  currentStage: z.currentStage ?? 'INITIAL',
                                  nextStage: next,
                                })
                              }
                            >
                              {vi.overview.changeStage}
                            </button>
                          ) : (
                            <span className="vf-muted-text">{vi.overview.stageFinalLabel}</span>
                          );
                        })()
                      ) : (
                        <button
                          type="button"
                          className="vf-link-btn"
                          onClick={() =>
                            setCycleModal({
                              zoneId: z.zoneId,
                              zoneName: z.zoneName,
                              cultivar: 'Tomato',
                              plantingDate: new Date().toISOString().slice(0, 10),
                            })
                          }
                        >
                          {vi.overview.startCycle}
                        </button>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        <section className="vf-panel">
          <div className="vf-panel-head">
            <h2>{vi.overview.resourcesTitle}</h2>
          </div>

          <div className="vf-ov-res-list">
            <div className="vf-ov-res-row">
              <span className="vf-ov-res-label">{vi.overview.workersLabel}</span>
              <div className="vf-ov-res-bar">
                <div
                  className={`vf-ov-res-fill ${res.activeWorkers < res.totalWorkers ? 'is-danger' : 'is-ok'}`}
                  style={{ width: `${pct(res.activeWorkers, res.totalWorkers)}%` }}
                />
              </div>
              <span className="vf-ov-res-val">
                {res.activeWorkers}/{res.totalWorkers} {vi.overview.workersCountSuffix}
              </span>
              <span
                className={`vf-ov-res-note ${
                  res.totalWorkers === 0
                    ? 'is-muted'
                    : res.activeWorkers < res.totalWorkers
                      ? 'is-danger'
                      : 'is-ok'
                }`}
              >
                {res.totalWorkers === 0
                  ? vi.overview.noDataShort
                  : res.activeWorkers < res.totalWorkers
                    ? `${vi.overview.missingPrefix} ${res.totalWorkers - res.activeWorkers}`
                    : vi.overview.sufficient}
              </span>
            </div>

            <div className="vf-ov-res-row">
              <span className="vf-ov-res-label">{vi.overview.equipmentLabel}</span>
              <div className="vf-ov-res-bar">
                <div
                  className={`vf-ov-res-fill ${res.readyEquipment < res.totalEquipment ? 'is-warn' : 'is-ok'}`}
                  style={{ width: `${pct(res.readyEquipment, res.totalEquipment)}%` }}
                />
              </div>
              <span className="vf-ov-res-val">
                {res.readyEquipment}/{res.totalEquipment} {vi.overview.equipmentCountSuffix}
              </span>
              <span
                className={`vf-ov-res-note ${
                  res.totalEquipment === 0
                    ? 'is-muted'
                    : maintEquipmentCount > 0
                      ? 'is-warn'
                      : 'is-ok'
                }`}
              >
                {res.totalEquipment === 0
                  ? vi.overview.noDataShort
                  : maintEquipmentCount > 0
                    ? `${maintEquipmentCount} ${vi.overview.maintSuffix}`
                    : vi.overview.sufficient}
              </span>
            </div>

            <div className="vf-ov-res-row">
              <span className="vf-ov-res-label">{vi.overview.materialsLabel}</span>
              <div className="vf-ov-res-bar">
                <div
                  className="vf-ov-res-fill is-ok"
                  style={{ width: `${pct(res.availableMaterials, res.totalMaterials)}%` }}
                />
              </div>
              <span className="vf-ov-res-val">
                {res.availableMaterials}/{res.totalMaterials} {vi.overview.materialsCountSuffix}
              </span>
              <span className="vf-ov-res-note is-muted">
                {res.totalMaterials === 0 ? vi.overview.noDataShort : vi.overview.noScheduleCheck}
              </span>
            </div>

            <div className="vf-ov-res-row">
              <span className="vf-ov-res-label">{vi.overview.waterLabel}</span>
              <div className="vf-ov-res-bar">
                <div
                  className="vf-ov-res-fill is-ok"
                  style={{ width: `${pct(res.availableWaterLiters, res.capacityWaterLiters)}%` }}
                />
              </div>
              <span className="vf-ov-res-val">
                {res.availableWaterLiters} / {res.capacityWaterLiters} {vi.overview.literUnit}
              </span>
              <span className="vf-ov-res-note is-muted">
                {res.capacityWaterLiters === 0
                  ? vi.overview.noDataShort
                  : vi.overview.noScheduleCheck}
              </span>
            </div>
          </div>
        </section>
      </div>

      <div className="vf-overview-side">
        <section className="vf-panel">
          <div className="vf-panel-head">
            <h2>{vi.overview.attentionTitle}</h2>
          </div>

          <div className="vf-ov-attention-list">
            {overview.blockedTasks.map((task) => (
              <div key={task.title} className="vf-ov-attention-block">
                <div className="vf-ov-attention-item">
                  <span className="vf-dot is-high" />
                  <strong>{task.title}</strong>
                </div>
                {task.reason && <p className="vf-ov-attention-sub">{task.reason}</p>}
                <Button
                  className="vf-btn--full vf-btn--compact"
                  disabled
                  title={vi.overview.rescheduleSoon}
                >
                  {vi.overview.rescheduleBtn}
                </Button>
              </div>
            ))}
            {overview.pendingProposals > 0 && (
              <div className="vf-ov-attention-block">
                <div className="vf-ov-attention-item">
                  <span className="vf-dot is-medium" />
                  <strong>
                    {overview.pendingProposals} {vi.overview.pendingProposalsItem}
                  </strong>
                </div>
                {overview.pendingProposalTitles.length > 0 && (
                  <ul className="vf-ov-proposal-list">
                    {overview.pendingProposalTitles.map((title) => (
                      <li key={title}>{title}</li>
                    ))}
                  </ul>
                )}
              </div>
            )}
            {offlineCount > 0 && (
              <div className="vf-ov-attention-block">
                <div className="vf-ov-attention-item">
                  <span className="vf-dot is-insufficient" />
                  <strong>
                    {offlineCount} {vi.overview.offlineSourceItem}
                  </strong>
                </div>
              </div>
            )}
            {!hasAttention && <p className="vf-muted-text">{vi.overview.noAttention}</p>}
          </div>
        </section>

        <section className="vf-panel">
          <div className="vf-panel-head">
            <h2>{vi.overview.progressTitle}</h2>
            <button type="button" className="vf-link-btn" onClick={() => onNavigate('risk')}>
              {vi.overview.viewSchedule}
            </button>
          </div>

          <div className="vf-ov-progress-hero">
            <strong>
              {tp.completed}/{totalTasks}
            </strong>
            <span>{vi.overview.tasksCompletedSuffix}</span>
          </div>

          <div className="vf-ov-progress-segments" aria-hidden="true">
            <span className="seg is-done" style={{ flex: Math.max(tp.completed, 0.2) }} />
            <span className="seg is-active" style={{ flex: Math.max(tp.inProgress, 0.2) }} />
            <span className="seg is-late" style={{ flex: Math.max(tp.overdue, 0.2) }} />
            <span className="seg is-wait" style={{ flex: Math.max(tp.pending, 0.2) }} />
          </div>

          <div className="vf-ov-progress-rows">
            <div className="vf-ov-progress-row">
              <span>
                <i className="vf-dot is-low" /> {vi.overview.statusCompleted}
              </span>
              <strong>{tp.completed}</strong>
            </div>
            <div className="vf-ov-progress-row">
              <span>
                <i className="vf-dot is-blue" /> {vi.overview.statusInProgress}
              </span>
              <strong>{tp.inProgress}</strong>
            </div>
            <div className="vf-ov-progress-row">
              <span>
                <i className="vf-dot is-high" /> {vi.overview.statusOverdue}
              </span>
              <strong>{tp.overdue}</strong>
            </div>
            <div className="vf-ov-progress-row">
              <span>
                <i className="vf-dot is-insufficient" /> {vi.overview.statusPending}
              </span>
              <strong>{tp.pending}</strong>
            </div>
          </div>
        </section>
      </div>

      {stageModal && (
        <div className="vf-modal-backdrop" role="dialog" aria-modal="true">
          <div className="vf-modal-card">
            <h3>
              {vi.overview.stageModalTitle} {vi.common.separator} {stageModal.zoneName}
            </h3>
            <p className="vf-panel-sub">
              {vi.overview.stageConfirmPrefix}
            </p>
            <div className="vf-stage-transition-box">
              <span>
                {vi.overview.stageFromLabel}:{' '}
                <strong>{formatStageName(stageModal.currentStage)}</strong>
              </span>
              <span>
                {vi.overview.stageToLabel}:{' '}
                <strong>{formatStageName(stageModal.nextStage)}</strong>
              </span>
            </div>
            <div className="vf-modal-actions">
              <Button
                variant="secondary"
                className="vf-btn--compact"
                disabled={saving}
                onClick={() => setStageModal(null)}
              >
                {vi.overview.cancelAction}
              </Button>
              <Button
                className="vf-btn--compact"
                disabled={saving}
                onClick={() => void handleSaveStage()}
              >
                {vi.overview.saveAction}
              </Button>
            </div>
          </div>
        </div>
      )}

      {cycleModal && (
        <div className="vf-modal-backdrop" role="dialog" aria-modal="true">
          <div className="vf-modal-card">
            <h3>
              {vi.overview.startModalTitle} {vi.common.separator} {cycleModal.zoneName}
            </h3>
            <FormField
              id="cycle-cultivar"
              label={vi.overview.cultivarLabel}
              value={cycleModal.cultivar}
              onChange={(e) => setCycleModal({ ...cycleModal, cultivar: e.target.value })}
            />
            <FormField
              id="cycle-date"
              label={vi.overview.plantingDateLabel}
              type="date"
              value={cycleModal.plantingDate}
              onChange={(e) => setCycleModal({ ...cycleModal, plantingDate: e.target.value })}
            />
            <div className="vf-modal-actions">
              <Button
                variant="secondary"
                className="vf-btn--compact"
                disabled={saving}
                onClick={() => setCycleModal(null)}
              >
                {vi.overview.cancelAction}
              </Button>
              <Button
                className="vf-btn--compact"
                disabled={saving}
                onClick={() => void handleCreateCycle()}
              >
                {vi.overview.saveAction}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
