package com.devicemon.alert.repository;

import com.devicemon.alert.entity.AlertInstance;
import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.common.access.DeviceAccessSql;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlertInstanceRepository extends JpaRepository<AlertInstance, UUID> {

    /** At most one row thanks to the partial unique index alert_one_open_per_rule. */
    Optional<AlertInstance> findByRuleIdAndStatus(UUID ruleId, AlertStatus status);

    List<AlertInstance> findByDeviceIdAndStatus(UUID deviceId, AlertStatus status);

    String VISIBLE_ALERTS = """
            FROM alert_instance a
             WHERE (CAST(:status AS varchar) IS NULL OR a.status = CAST(:status AS varchar))
               AND (CAST(:deviceId AS uuid) IS NULL OR a.device_id = CAST(:deviceId AS uuid))
               AND (CAST(:ruleId AS uuid) IS NULL OR a.rule_id = CAST(:ruleId AS uuid))
               AND (CAST(:severity AS varchar) IS NULL OR a.severity = CAST(:severity AS varchar))
               AND (:admin = TRUE OR a.device_id IN (""" + DeviceAccessSql.ACCESSIBLE_DEVICE_IDS + "))";

    /** Enum filters are passed as strings: native query, columns are VARCHAR. */
    @Query(nativeQuery = true,
            value = "SELECT a.* " + VISIBLE_ALERTS + " ORDER BY a.opened_at DESC",
            countQuery = "SELECT count(*) " + VISIBLE_ALERTS)
    Page<AlertInstance> searchVisible(@Param("status") String status,
                                      @Param("deviceId") UUID deviceId,
                                      @Param("ruleId") UUID ruleId,
                                      @Param("severity") String severity,
                                      @Param("admin") boolean admin,
                                      @Param("orgId") UUID orgId,
                                      @Param("userId") UUID userId,
                                      Pageable pageable);
}
