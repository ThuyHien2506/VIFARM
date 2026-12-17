import { Button } from '../../shared/components/Button';
import { StateNotice } from '../../shared/components/StateNotice';
import { StatusBadge, type BadgeTone } from '../../shared/components/StatusBadge';
import {
  formatDateTime,
  formatMissingReason,
  formatRiskLevel,
  formatScore,
} from '../../shared/utils/format';
import type { RiskAssessment } from './api';
import vi from '../../locales/vi.json';

type RiskTabProps = {
  assessments: RiskAssessment[];
  timezone: string;
  hasCycle: boolean;
  running: boolean;
  onRunAssessment: () => void;
};

function toneForRisk(level: RiskAssessment['riskLevel']): BadgeTone {
  if (level === 'HIGH') return 'danger';
  if (level === 'MEDIUM') return 'warning';
  if (level === 'LOW') return 'success';
  return 'neutral';
}

function toneForStatus(status: RiskAssessment['status']): BadgeTone {
  if (status === 'SUCCEEDED') return 'success';
  if (status === 'INSUFFICIENT_DATA') return 'warning';
  return 'danger';
}

export function RiskTab({
  assessments,
  timezone,
  hasCycle,
  running,
  onRunAssessment,
}: RiskTabProps) {
  const latest = assessments[0] ?? null;
  const evidence = latest?.evidence ?? {};

  return (
    <div className="vf-stack">
      <div className="vf-section-bar">
        <div>
          <h2>{vi.dataRisk.riskTitle}</h2>
          <p className="vf-muted">{vi.dataRisk.riskSubtitle}</p>
        </div>
        <Button disabled={!hasCycle || running} onClick={onRunAssessment}>
          {running ? vi.dataRisk.runningAssessment : vi.dataRisk.runAssessment}
        </Button>
      </div>

      {!hasCycle && <StateNotice kind="empty" message={vi.dataRisk.selectCyclePrompt} />}
      {hasCycle && !latest && (
        <StateNotice kind="empty" message={vi.dataRisk.noAssessments} />
      )}

      {latest && (
        <>
          {latest.status === 'INSUFFICIENT_DATA' && (
            <div className="vf-notice vf-notice--warning" role="status">
              <div className="vf-notice-header">
                <StatusBadge label={vi.dataRisk.insufficientData} tone="warning" />
                <span>{formatDateTime(latest.assessedAt, timezone)}</span>
              </div>
              <p className="vf-notice-title">{vi.dataRisk.insufficientNote}</p>
              <ul className="vf-reason-list">
                {latest.missingReasons.map((reason) => (
                  <li key={reason}>{formatMissingReason(reason)}</li>
                ))}
              </ul>
            </div>
          )}

          <div className="vf-kpi-grid">
            <div className="vf-card vf-kpi-card">
              <span className="vf-kpi-label">{vi.dataRisk.hazardScore}</span>
              <strong className="vf-kpi-value">{formatScore(latest.hazardScore)}</strong>
              <span className="vf-kpi-sub">{vi.dataRisk.heatStressLabel}</span>
            </div>
            <div className="vf-card vf-kpi-card">
              <span className="vf-kpi-label">{vi.dataRisk.impactScore}</span>
              <strong className="vf-kpi-value">{formatScore(latest.impactScore)}</strong>
              <span className="vf-kpi-sub">{vi.dataRisk.stageImpactLabel}</span>
            </div>
            <div className="vf-card vf-kpi-card">
              <span className="vf-kpi-label">{vi.dataRisk.riskScore}</span>
              <strong className="vf-kpi-value">{formatScore(latest.riskScore)}</strong>
              <span className="vf-kpi-sub">{vi.common.riskFormula}</span>
            </div>
            <div className="vf-card vf-kpi-card">
              <span className="vf-kpi-label">{vi.dataRisk.riskLevel}</span>
              <div className="vf-kpi-badge">
                <StatusBadge
                  label={
                    latest.status === 'SUCCEEDED'
                      ? formatRiskLevel(latest.riskLevel)
                      : vi.dataRisk.insufficientData
                  }
                  tone={
                    latest.status === 'SUCCEEDED'
                      ? toneForRisk(latest.riskLevel)
                      : toneForStatus(latest.status)
                  }
                />
              </div>
              <span className="vf-kpi-sub">
                {vi.dataRisk.configVersion}: {latest.configVersion}
              </span>
            </div>
          </div>

          <section className="vf-card vf-evidence-card">
            <h3>{vi.dataRisk.evidenceTitle}</h3>
            <dl className="vf-evidence-grid">
              <div>
                <dt>{vi.dataRisk.observationCount}</dt>
                <dd>{String(evidence.observationCount ?? '--')}</dd>
              </div>
              <div>
                <dt>{vi.dataRisk.coveredHours}</dt>
                <dd>{String(evidence.coveredHours ?? '--')} / 72 h</dd>
              </div>
              <div>
                <dt>{vi.dataRisk.dominantBranch}</dt>
                <dd>{String(evidence.dominantBranch ?? '--')}</dd>
              </div>
              <div>
                <dt>{vi.dataRisk.dhHot}</dt>
                <dd>{String(evidence.dhHot ?? '--')} {vi.common.degreeHoursUnit}</dd>
              </div>
              <div>
                <dt>{vi.dataRisk.dhCold}</dt>
                <dd>{String(evidence.dhCold ?? '--')} {vi.common.degreeHoursUnit}</dd>
              </div>
              <div>
                <dt>{vi.dataRisk.assessedAt}</dt>
                <dd>{formatDateTime(latest.assessedAt, timezone)}</dd>
              </div>
            </dl>
          </section>
        </>
      )}

      {assessments.length > 0 && (
        <section className="vf-card vf-table-card">
          <h3>{vi.dataRisk.assessmentHistory}</h3>
          <div className="vf-table-wrap">
            <table className="vf-table">
              <thead>
                <tr>
                  <th>{vi.dataRisk.assessedAt}</th>
                  <th>{vi.dataRisk.statusCol}</th>
                  <th>H</th>
                  <th>I</th>
                  <th>R</th>
                  <th>{vi.dataRisk.riskLevel}</th>
                </tr>
              </thead>
              <tbody>
                {assessments.map((item) => (
                  <tr key={item.id}>
                    <td>{formatDateTime(item.assessedAt, timezone)}</td>
                    <td>
                      <StatusBadge
                        label={
                          item.status === 'SUCCEEDED'
                            ? vi.dataRisk.succeeded
                            : item.status === 'FAILED' ? vi.riskPage.failed : vi.dataRisk.insufficientData
                        }
                        tone={toneForStatus(item.status)}
                      />
                    </td>
                    <td>{formatScore(item.hazardScore)}</td>
                    <td>{formatScore(item.impactScore)}</td>
                    <td>{formatScore(item.riskScore)}</td>
                    <td>
                      <StatusBadge
                        label={formatRiskLevel(item.riskLevel)}
                        tone={toneForRisk(item.riskLevel)}
                      />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </div>
  );
}
