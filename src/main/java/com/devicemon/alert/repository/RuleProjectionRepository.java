package com.devicemon.alert.repository;

import com.devicemon.alert.entity.RuleProjection;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RuleProjectionRepository extends JpaRepository<RuleProjection, UUID> {

    /**
     * FOR SHARE: serializes evaluation with concurrent rule changes. If a disable/delete
     * commits first, the row no longer matches and is skipped; if evaluation commits first, the
     * rule listener then sees (and closes) any alert it opened. No alert can be left open for a
     * disabled rule. Ordered by id for a deterministic lock order.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("""
            SELECT r FROM RuleProjection r
             WHERE r.deviceId = :deviceId AND r.metricName = :metricName
               AND r.enabled = true AND r.deleted = false
             ORDER BY r.ruleId
            """)
    List<RuleProjection> lockEvaluableRules(@Param("deviceId") UUID deviceId,
                                            @Param("metricName") String metricName);

    /** Returns 1 if applied, 0 if the event was stale (older or same version). */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO rule_projection
                   (rule_id, device_id, metric_name, operator, threshold, severity, enabled, deleted, version)
            VALUES (:ruleId, :deviceId, :metricName, :operator, :threshold, :severity, :enabled, :deleted, :version)
            ON CONFLICT (rule_id) DO UPDATE SET
                   metric_name = EXCLUDED.metric_name, operator = EXCLUDED.operator,
                   threshold = EXCLUDED.threshold, severity = EXCLUDED.severity,
                   enabled = EXCLUDED.enabled, deleted = EXCLUDED.deleted, version = EXCLUDED.version
             WHERE rule_projection.version < EXCLUDED.version
            """)
    int upsert(@Param("ruleId") UUID ruleId, @Param("deviceId") UUID deviceId,
               @Param("metricName") String metricName, @Param("operator") String operator,
               @Param("threshold") double threshold, @Param("severity") String severity,
               @Param("enabled") boolean enabled, @Param("deleted") boolean deleted,
               @Param("version") long version);
}
