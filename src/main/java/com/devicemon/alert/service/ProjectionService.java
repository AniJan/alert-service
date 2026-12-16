package com.devicemon.alert.service;

import com.devicemon.alert.entity.AlertInstance;
import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.alert.enums.CloseReason;
import com.devicemon.alert.repository.AlertInstanceRepository;
import com.devicemon.alert.repository.RuleProjectionRepository;
import com.devicemon.common.access.DeviceProjectionStore;
import com.devicemon.events.DeviceSnapshotEvent;
import com.devicemon.events.DeviceStatus;
import com.devicemon.events.RuleSnapshotEvent;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies rule/device changes to local projections and closes alerts that lost their basis. */
@Service
@Slf4j
@RequiredArgsConstructor
public class ProjectionService {

    private final RuleProjectionRepository rules;
    private final DeviceProjectionStore devices;
    private final AlertInstanceRepository alerts;
    private final AlertEventPublisher events;

    @Transactional
    public void onRuleSnapshot(RuleSnapshotEvent e) {
        int applied = rules.upsert(e.ruleId(), e.deviceId(), e.metricName(), e.operator().name(), e.threshold(),
                e.severity().name(), e.enabled(), e.deleted(), e.version());
        if (applied == 0) {
            return; // stale or duplicate
        }
        if (!e.isEvaluable()) {
            CloseReason reason = e.deleted() ? CloseReason.RULE_DELETED : CloseReason.RULE_DISABLED;
            alerts.findByRuleIdAndStatus(e.ruleId(), AlertStatus.OPEN)
                    .ifPresent(a -> closeAdministratively(a, e.occurredAt(), reason));
        }
        // Threshold/operator change on an enabled rule: the open alert (if any) stays and is
        // re-judged by the next reading. Re-evaluating immediately against
        // RuleEvaluationState.lastValue is a possible refinement (ask the product owner).
    }

    @Transactional
    public void onDeviceSnapshot(DeviceSnapshotEvent e) {
        boolean applied = devices.apply(e.deviceId(), e.status().name(), e.customerOrgId(), e.technicianIds(),
                e.version());
        if (applied && e.status() == DeviceStatus.INACTIVE) {
            alerts.findByDeviceIdAndStatus(e.deviceId(), AlertStatus.OPEN)
                    .forEach(a -> closeAdministratively(a, e.occurredAt(), CloseReason.DEVICE_DEACTIVATED));
        }
    }

    private void closeAdministratively(AlertInstance alert, Instant at, CloseReason reason) {
        if (alert.close(at, reason)) {
            events.closed(alert);
            log.info("Alert {} CLOSED ({})", alert.getId(), reason);
        }
    }
}
