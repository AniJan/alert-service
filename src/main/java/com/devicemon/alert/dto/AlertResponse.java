package com.devicemon.alert.dto;

import com.devicemon.alert.entity.AlertInstance;
import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.alert.enums.CloseReason;
import com.devicemon.events.ComparisonOperator;
import com.devicemon.events.Severity;
import java.time.Instant;
import java.util.UUID;

public record AlertResponse(
        UUID id,
        UUID deviceId,
        UUID ruleId,
        String metricName,
        ComparisonOperator operator,
        double threshold,
        double triggerValue,
        Severity severity,
        AlertStatus status,
        Instant openedAt,
        Instant closedAt,
        CloseReason closeReason,
        Double closeValue) {

    public static AlertResponse from(AlertInstance a) {
        return new AlertResponse(a.getId(), a.getDeviceId(), a.getRuleId(), a.getMetricName(), a.getOperator(),
                a.getThreshold(), a.getTriggerValue(), a.getSeverity(), a.getStatus(), a.getOpenedAt(),
                a.getClosedAt(), a.getCloseReason(), a.getCloseValue());
    }
}
