import { useCallback, useEffect, useMemo, useState } from 'react';
import vi from '../../locales/vi.json';
import { StateNotice } from '../../shared/components/StateNotice';
import {
  formatDateTime,
  formatEvidenceSource,
  formatHazardType,
  formatMissingReason,
  formatRiskLevel,
  formatScore,
  formatShortDate,
  formatShortDateTime,
  formatTimeOnly,
} from '../../shared/utils/format';
import { type Zone, fetchZones } from '../farm-context/api';
import {
  type FarmRiskSummary,
  fetchFarmRiskSummary,
} from './api';

type RiskPageProps = {
  authorization: string;
  farmId: string;
  timezone: string;
};

type RangeOption = 7 | 30 | null;

function RiskLevelBars({
  status,
  level,
}: {
  status: 'SUCCEEDED' | 'INSUFFICIENT_DATA' | 'FAILED';
  level: 'HIGH' | 'MEDIUM' | 'LOW' | null;
}) {
  if (status !== 'SUCCEEDED' || !level) {
    return (
      <span className="vf-risk-bars is-insufficient">
        <span className="vf-bars-icon" aria-hidden="true">
          <span className="bar b1" />
          <span className="bar b2" />
          <span className="bar b3" />
        </span>
        <span className="vf-risk-label-muted">{vi.riskPage.insufficient}</span>
      </span>
    );
  }
  const cls =
    level === 'HIGH' ? 'is-high' : level === 'MEDIUM' ? 'is-medium' : 'is-low';
  return (
    <span className={`vf-risk-bars ${cls}`}>
      <span className="vf-bars-icon" aria-hidden="true">
        <span className="bar b1" />
        <span className="bar b2" />
        <span className="bar b3" />
      </span>
      <span className="vf-risk-label">{formatRiskLevel(level)}</span>
    </span>
  );
}

function cellToneClass(
  status: 'SUCCEEDED' | 'INSUFFICIENT_DATA' | 'FAILED',
  level: 'HIGH' | 'MEDIUM' | 'LOW' | null
): string {
  if (status !== 'SUCCEEDED' || !level) return 'is-insufficient';
  if (level === 'HIGH') return 'is-high';
  if (level === 'MEDIUM') return 'is-medium';
  return 'is-low';
}

export function RiskPage({ authorization, farmId, timezone }: RiskPageProps) {
  const [zones, setZones] = useState<Zone[]>([]);
  const [zoneFilter, setZoneFilter] = useState('');
  const [hazardFilter, setHazardFilter] = useState('');
  const [daysFilter, setDaysFilter] = useState<RangeOption>(7);

  const [summary, setSummary] = useState<FarmRiskSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [selectedRowId, setSelectedRowId] = useState<string | null>(null);

  useEffect(() => {
    if (!farmId) {
      setZones([]);
      setZoneFilter('');
      return;
    }
    let active = true;
    fetchZones(farmId, authorization)
      .then((list) => {
        if (!active) return;
        setZones(list);
      })
      .catch(() => {
        if (active) setError(vi.dataRisk.loadError);
      });
    return () => {
      active = false;
    };
  }, [farmId, authorization]);

  const loadSummary = useCallback(async () => {
    if (!farmId) {
      setSummary(null);
      setLoading(false);
      return;
    }
    setLoading(true);
    setError('');
    try {
      const data = await fetchFarmRiskSummary(farmId, authorization, {
        zoneId: zoneFilter || undefined,
        hazardType: hazardFilter || undefined,
        days: daysFilter,
      });
      setSummary(data);
    } catch {
      setError(vi.dataRisk.loadError);
    } finally {
      setLoading(false);
    }
  }, [farmId, authorization, zoneFilter, hazardFilter, daysFilter]);

  useEffect(() => {
    void loadSummary();
  }, [loadSummary]);

  const matrixZones = useMemo(() => {
    if (!summary) return [];
    const seen = new Map<string, string>();
    for (const cell of summary.matrix) {
      if (!seen.has(cell.zoneId)) seen.set(cell.zoneId, cell.zoneName);
    }
    return Array.from(seen.entries()).map(([id, name]) => ({ id, name }));
  }, [summary]);

  const matrixHazards = useMemo(() => {
    if (!summary) return [];
    const set = new Set<string>();
    for (const cell of summary.matrix) set.add(cell.hazardType);
    return Array.from(set);
  }, [summary]);

  const hazardOptions = useMemo(() => {
    const set = new Set<string>(['HEAT_STRESS']);
    if (summary) {
      for (const cell of summary.matrix) set.add(cell.hazardType);
      for (const row of summary.recentAssessments) set.add(row.hazardType);
    }
    return Array.from(set);
  }, [summary]);

  const trendMax = useMemo(() => {
    if (!summary || summary.dailyTrend.length === 0) return 1;
    return Math.max(
      1,
      ...summary.dailyTrend.map((d) => d.high + d.medium + d.low + d.insufficient)
    );
  }, [summary]);

  const heatmapDates = useMemo(() => {
    if (!summary) return [];
    const set = new Set<string>();
    for (const item of summary.dailyMatrix) set.add(item.date);
    return Array.from(set).sort();
  }, [summary]);

  const heatmapHazards = useMemo(() => {
    if (!summary) return [];
    const set = new Set<string>();
    for (const item of summary.dailyMatrix) set.add(item.hazardType);
    return Array.from(set);
  }, [summary]);

  const selectedRow = useMemo(
    () => summary?.recentAssessments.find((r) => r.id === selectedRowId) ?? null,
    [summary, selectedRowId]
  );

  const counts = summary?.counts ?? { high: 0, medium: 0, low: 0, insufficient: 0 };

  return (
    <div className="vf-page-stack">
      <div className="vf-toolbar">
        <div className="vf-toolbar-left">
          <select
            aria-label={vi.riskPage.filterZone}
            className="vf-toolbar-select"
            value={zoneFilter}
            onChange={(e) => setZoneFilter(e.target.value)}
          >
            <option value="">{vi.riskPage.allZones}</option>
            {zones.map((z) => (
              <option key={z.id} value={z.id}>
                {z.name}
              </option>
            ))}
          </select>

          <select
            aria-label={vi.riskPage.filterHazard}
            className="vf-toolbar-select"
            value={hazardFilter}
            onChange={(e) => setHazardFilter(e.target.value)}
          >
            <option value="">{vi.riskPage.allHazards}</option>
            {hazardOptions.map((h) => (
              <option key={h} value={h}>
                {formatHazardType(h)}
              </option>
            ))}
          </select>

          <fieldset className="vf-segmented" aria-label={vi.riskPage.rangeAria}>
            <button
              type="button"
              className={`vf-seg-btn ${daysFilter === 7 ? 'is-active' : ''}`}
              onClick={() => setDaysFilter(7)}
            >
              {vi.riskPage.range7d}
            </button>
            <button
              type="button"
              className={`vf-seg-btn ${daysFilter === 30 ? 'is-active' : ''}`}
              onClick={() => setDaysFilter(30)}
            >
              {vi.riskPage.range30d}
            </button>
            <button
              type="button"
              className={`vf-seg-btn ${daysFilter === null ? 'is-active' : ''}`}
              onClick={() => setDaysFilter(null)}
            >
              {vi.riskPage.rangeSeason}
            </button>
          </fieldset>
        </div>

        <div className="vf-toolbar-right">
          <span className="vf-updated-label">
            {vi.riskPage.assessedAtPrefix}{' '}
            {summary?.lastAssessedAt
              ? formatTimeOnly(summary.lastAssessedAt, timezone)
              : vi.common.emDash}
          </span>
          <button
            type="button"
            className={`vf-refresh-icon-btn ${loading ? 'is-spinning' : ''}`}
            aria-label={vi.common.refresh}
            title={vi.common.refresh}
            disabled={loading}
            onClick={() => void loadSummary()}
          >
            <svg
              width="18"
              height="18"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              strokeLinejoin="round"
              aria-hidden="true"
            >
              <title>{vi.common.refresh}</title>
              <path d="M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8" />
              <path d="M21 3v5h-5" />
              <path d="M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16" />
              <path d="M8 16H3v5" />
            </svg>
          </button>
        </div>
      </div>

      {error && <StateNotice kind="error" message={error} />}
      {loading && !summary && <StateNotice kind="loading" message={vi.common.loading} />}

      {summary && (
        <>
          <div className="vf-kpi-grid">
            <div className="vf-summary-card">
              <div className="vf-summary-head">
                <span className="vf-dot is-high" />
                <span>{vi.riskPage.high}</span>
              </div>
              <strong className="vf-summary-value">{counts.high}</strong>
              <span className="vf-summary-sub">{vi.riskPage.pairUnit}</span>
            </div>

            <div className="vf-summary-card">
              <div className="vf-summary-head">
                <span className="vf-dot is-medium" />
                <span>{vi.riskPage.medium}</span>
              </div>
              <strong className="vf-summary-value">{counts.medium}</strong>
              <span className="vf-summary-sub">{vi.riskPage.pairUnit}</span>
            </div>

            <div className="vf-summary-card">
              <div className="vf-summary-head">
                <span className="vf-dot is-low" />
                <span>{vi.riskPage.low}</span>
              </div>
              <strong className="vf-summary-value">{counts.low}</strong>
              <span className="vf-summary-sub">{vi.riskPage.pairUnit}</span>
            </div>

            <div className="vf-summary-card">
              <div className="vf-summary-head">
                <span className="vf-dot is-insufficient" />
                <span>{vi.riskPage.insufficient}</span>
              </div>
              <strong className="vf-summary-value">{counts.insufficient}</strong>
              <span className="vf-summary-sub">{vi.riskPage.pairUnit}</span>
            </div>
          </div>

          <section className="vf-panel">
            <div className="vf-panel-head">
              <div>
                <h2>{vi.riskPage.matrixTitle}</h2>
                <p className="vf-panel-sub">{vi.riskPage.matrixSub}</p>
              </div>
              <div className="vf-legend-inline">
                <span>
                  <i className="vf-legend-swatch is-high" /> {vi.riskPage.high}
                </span>
                <span>
                  <i className="vf-legend-swatch is-medium" /> {vi.riskPage.medium}
                </span>
                <span>
                  <i className="vf-legend-swatch is-low" /> {vi.riskPage.low}
                </span>
                <span>
                  <i className="vf-legend-swatch is-insufficient" /> {vi.riskPage.insufficient}
                </span>
              </div>
            </div>

            {matrixZones.length === 0 ? (
              <StateNotice kind="empty" message={vi.dataRisk.noAssessments} />
            ) : (
              <div className="vf-matrix-wrap">
                <div
                  className="vf-matrix-grid"
                  style={{
                    gridTemplateColumns: `120px repeat(${matrixHazards.length}, minmax(100px, 1fr))`,
                  }}
                >
                  <div className="vf-matrix-corner" />
                  {matrixHazards.map((h) => (
                    <div key={h} className="vf-matrix-col-head">
                      {formatHazardType(h)}
                    </div>
                  ))}

                  {matrixZones.map((zone) => (
                    <div key={zone.id} className="vf-matrix-row-contents">
                      <div className="vf-matrix-row-head">{zone.name}</div>
                      {matrixHazards.map((h) => {
                        const cell = summary.matrix.find(
                          (c) => c.zoneId === zone.id && c.hazardType === h
                        );
                        if (!cell) {
                          return (
                            <div key={h} className="vf-matrix-cell is-insufficient">
                              {vi.common.emDash}
                            </div>
                          );
                        }
                        const tone = cellToneClass(cell.status, cell.riskLevel);
                        return (
                          <div key={h} className={`vf-matrix-cell ${tone}`}>
                            {cell.status === 'SUCCEEDED'
                              ? formatScore(cell.riskScore)
                              : vi.riskPage.insufficient}
                          </div>
                        );
                      })}
                    </div>
                  ))}
                </div>
              </div>
            )}
          </section>

          <div className="vf-two-col-charts">
            <section className="vf-panel">
              <div className="vf-panel-head">
                <h2>{vi.riskPage.trendTitle}</h2>
              </div>
              <div className="vf-legend-inline vf-legend-inline--left">
                <span>
                  <i className="vf-dot is-high" /> {vi.riskPage.high}
                </span>
                <span>
                  <i className="vf-dot is-medium" /> {vi.riskPage.medium}
                </span>
                <span>
                  <i className="vf-dot is-low" /> {vi.riskPage.low}
                </span>
                <span>
                  <i className="vf-dot is-insufficient" /> {vi.riskPage.insufficient}
                </span>
              </div>

              {summary.dailyTrend.length === 0 ? (
                <StateNotice kind="empty" message={vi.riskPage.noTrend} />
              ) : (
                <div className="vf-stacked-bars">
                  {summary.dailyTrend.map((point) => {
                    const hPct = (point.high / trendMax) * 100;
                    const mPct = (point.medium / trendMax) * 100;
                    const lPct = (point.low / trendMax) * 100;
                    const iPct = (point.insufficient / trendMax) * 100;
                    return (
                      <div key={point.date} className="vf-bar-col">
                        <div className="vf-bar-track" title={point.date}>
                          {iPct > 0 && (
                            <div className="vf-bar-seg is-insufficient" style={{ height: `${iPct}%` }} />
                          )}
                          {hPct > 0 && (
                            <div className="vf-bar-seg is-high" style={{ height: `${hPct}%` }} />
                          )}
                          {mPct > 0 && (
                            <div className="vf-bar-seg is-medium" style={{ height: `${mPct}%` }} />
                          )}
                          {lPct > 0 && (
                            <div className="vf-bar-seg is-low" style={{ height: `${lPct}%` }} />
                          )}
                        </div>
                        <span className="vf-bar-label">{formatShortDate(point.date, timezone)}</span>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>

            <section className="vf-panel">
              <div className="vf-panel-head">
                <h2>{vi.riskPage.daysTitle}</h2>
              </div>
              {summary.hazardDays.length === 0 ? (
                <StateNotice kind="empty" message={vi.riskPage.noDays} />
              ) : (
                <div className="vf-progress-list">
                  {summary.hazardDays.map((item) => {
                    const pct = Math.min(100, (item.mediumOrHighDays / item.totalDays) * 100);
                    return (
                      <div key={item.hazardType} className="vf-progress-item">
                        <div className="vf-progress-meta">
                          <span>{formatHazardType(item.hazardType)}</span>
                          <span className="vf-muted-text">
                            {item.mediumOrHighDays} / {item.totalDays} {vi.riskPage.daysSuffix}
                          </span>
                        </div>
                        <div className="vf-progress-track">
                          <div className="vf-progress-fill" style={{ width: `${pct}%` }} />
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>
          </div>

          <section className="vf-panel">
            <div className="vf-panel-head">
              <div>
                <h2>{vi.riskPage.heatmapTitle}</h2>
                <p className="vf-panel-sub">{vi.riskPage.heatmapSub}</p>
              </div>
              <div className="vf-legend-inline">
                <span>
                  <i className="vf-dot is-high" /> {vi.riskPage.high}
                </span>
                <span>
                  <i className="vf-dot is-medium" /> {vi.riskPage.medium}
                </span>
                <span>
                  <i className="vf-dot is-low" /> {vi.riskPage.low}
                </span>
                <span>
                  <i className="vf-dot is-insufficient" /> {vi.riskPage.insufficient}
                </span>
              </div>
            </div>

            {heatmapDates.length === 0 ? (
              <StateNotice kind="empty" message={vi.riskPage.noDays} />
            ) : (
              <div className="vf-heatmap-wrap">
                <div
                  className="vf-heatmap-grid"
                  style={{
                    gridTemplateColumns: `140px repeat(${heatmapDates.length}, minmax(44px, 1fr))`,
                  }}
                >
                  <div />
                  {heatmapDates.map((d) => (
                    <div key={d} className="vf-heatmap-date">
                      {formatShortDate(d, timezone)}
                    </div>
                  ))}

                  {heatmapHazards.map((h) => (
                    <div key={h} className="vf-matrix-row-contents">
                      <div className="vf-heatmap-label">{formatHazardType(h)}</div>
                      {heatmapDates.map((d) => {
                        const cell = summary.dailyMatrix.find(
                          (item) => item.hazardType === h && item.date === d
                        );
                        const lvl = cell?.level ?? 'INSUFFICIENT_DATA';
                        const cls =
                          lvl === 'HIGH'
                            ? 'is-high'
                            : lvl === 'MEDIUM'
                              ? 'is-medium'
                              : lvl === 'LOW'
                                ? 'is-low'
                                : 'is-insufficient';
                        return (
                          <div
                            key={d}
                            className={`vf-heatmap-block ${cls}`}
                            title={`${formatHazardType(h)} (${d})`}
                          />
                        );
                      })}
                    </div>
                  ))}
                </div>
              </div>
            )}
          </section>

          <section className="vf-panel">
            <div className="vf-panel-head">
              <h2>{vi.riskPage.recentTitle}</h2>
            </div>

            {summary.recentAssessments.length === 0 ? (
              <StateNotice kind="empty" message={vi.dataRisk.noAssessments} />
            ) : (
              <div className="vf-table-wrap">
                <table className="vf-table vf-table--clean">
                  <thead>
                    <tr>
                      <th>{vi.riskPage.colZone}</th>
                      <th>{vi.riskPage.colHazard}</th>
                      <th>H</th>
                      <th>I</th>
                      <th>R</th>
                      <th>{vi.riskPage.colLevel}</th>
                      <th>{vi.riskPage.colEvidence}</th>
                      <th>{vi.riskPage.colAssessedAt}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {summary.recentAssessments.map((row) => (
                      <tr
                        key={row.id}
                        className={`vf-table-row-clickable ${selectedRowId === row.id ? 'is-selected' : ''}`}
                        onClick={() =>
                          setSelectedRowId((prev) => (prev === row.id ? null : row.id))
                        }
                      >
                        <td>{row.zoneName}</td>
                        <td>{formatHazardType(row.hazardType)}</td>
                        <td>{formatScore(row.hazardScore)}</td>
                        <td>{formatScore(row.impactScore)}</td>
                        <td className="vf-font-medium">{formatScore(row.riskScore)}</td>
                        <td>
                          <RiskLevelBars status={row.status} level={row.riskLevel} />
                        </td>
                        <td>{formatEvidenceSource(row.evidenceSource)}</td>
                        <td>{formatShortDateTime(row.assessedAt, timezone)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            {selectedRow && (
              <div className="vf-trace-drawer">
                <div className="vf-trace-head">
                  <strong>
                    {vi.riskPage.detailPrefix} {selectedRow.zoneName} {vi.common.separator}{' '}
                    {formatHazardType(selectedRow.hazardType)}
                  </strong>
                  <span className="vf-muted-text">
                    {formatDateTime(selectedRow.assessedAt, timezone)}
                  </span>
                </div>
                {selectedRow.status === 'INSUFFICIENT_DATA' && selectedRow.missingReasons.length > 0 && (
                  <ul className="vf-reason-list">
                    {selectedRow.missingReasons.map((reason) => (
                      <li key={reason}>{formatMissingReason(reason)}</li>
                    ))}
                  </ul>
                )}
                <dl className="vf-evidence-grid">
                  <div>
                    <dt>{vi.dataRisk.observationCount}</dt>
                    <dd>{String(selectedRow.evidence.observationCount ?? vi.common.emDash)}</dd>
                  </div>
                  <div>
                    <dt>{vi.dataRisk.coveredHours}</dt>
                    <dd>{String(selectedRow.evidence.coveredHours ?? vi.common.emDash)} / 72 h</dd>
                  </div>
                  <div>
                    <dt>{vi.dataRisk.dominantBranch}</dt>
                    <dd>{String(selectedRow.evidence.dominantBranch ?? vi.common.emDash)}</dd>
                  </div>
                  <div>
                    <dt>{vi.dataRisk.dhHot}</dt>
                    <dd>
                      {String(selectedRow.evidence.dhHot ?? vi.common.emDash)}{' '}
                      {vi.common.degreeHoursUnit}
                    </dd>
                  </div>
                  <div>
                    <dt>{vi.dataRisk.dhCold}</dt>
                    <dd>
                      {String(selectedRow.evidence.dhCold ?? vi.common.emDash)}{' '}
                      {vi.common.degreeHoursUnit}
                    </dd>
                  </div>
                </dl>
              </div>
            )}
          </section>
        </>
      )}
    </div>
  );
}
