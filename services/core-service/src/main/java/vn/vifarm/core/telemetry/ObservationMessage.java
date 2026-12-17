package vn.vifarm.core.telemetry;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

record ObservationMessage(UUID sourceId, UUID zoneId, String messageId,
                          String metric, BigDecimal value, String unit, Instant observedAt,
                          String channelKey) {}
