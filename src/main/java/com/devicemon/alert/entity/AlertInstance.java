package com.devicemon.alert.entity;

import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.alert.enums.CloseReason;
import com.devicemon.events.ComparisonOperator;
import com.devicemon.events.MetricReceivedEvent;
import com.devicemon.events.Severity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One occurrence of a rule violation. The rule's definition at trigger time (operator, threshold,
 * severity) is copied in, so the alert stays meaningful after the rule is edited or deleted.
 */
@Entity
@Table(name = "alert_instance")
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA
@Getter
public class AlertInstance {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID deviceId;

    @Column(nullable = false, updatable = false)
    private UUID ruleId;

    @Column(nullable = false, updatable = false, length = 64)
    private String metricName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 16)
    private ComparisonOperator operator;

    @Column(nullable = false, updatable = false)
    private double threshold;

    @Column(nullable = false, updatable = false)
    private double triggerValue;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 16)
    private Severity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AlertStatus status;

    /** Event time: when the violating measurement was taken. */
    @Column(nullable = false, updatable = false)
    private Instant openedAt;

    private Instant closedAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private CloseReason closeReason;

    @Column(nullable = false, updatable = false)
    private UUID openedByMetricId;

    private UUID closedByMetricId;

    private Double closeValue;

    @Version
    private Long version;

    public static AlertInstance open(RuleProjection rule, MetricReceivedEvent metric) {
        AlertInstance a = new AlertInstance();
        a.id = UUID.randomUUID();
        a.deviceId = metric.deviceId();
        a.ruleId = rule.getRuleId();
        a.metricName = metric.metricName();
        a.operator = rule.getOperator();
        a.threshold = rule.getThreshold();
        a.triggerValue = metric.value();
        a.severity = rule.getSeverity();
        a.status = AlertStatus.OPEN;
        a.openedAt = metric.measuredAt();
        a.openedByMetricId = metric.metricId();
        return a;
    }

    /** Auto-close because a measurement returned to normal. */
    public void recover(MetricReceivedEvent metric) {
        close(metric.measuredAt(), CloseReason.RECOVERED);
        this.closedByMetricId = metric.metricId();
        this.closeValue = metric.value();
    }

    /** Administrative close (rule disabled/deleted, device deactivated). Idempotent. */
    public boolean close(Instant at, CloseReason reason) {
        if (status == AlertStatus.CLOSED) {
            return false;
        }
        this.status = AlertStatus.CLOSED;
        this.closedAt = at.isBefore(openedAt) ? openedAt : at;
        this.closeReason = reason;
        return true;
    }

}
