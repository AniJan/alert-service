package com.devicemon.alert.entity;

import com.devicemon.events.ComparisonOperator;
import com.devicemon.events.Severity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Local, read-only copy of rules (written only via the version-guarded native upsert).
 * Deleted rules are kept with deleted=true so a re-delivered older snapshot cannot resurrect them.
 */
@Entity
@Table(name = "rule_projection")
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA
@Getter
public class RuleProjection {

    @Id
    private UUID ruleId;

    @Column(nullable = false)
    private UUID deviceId;

    @Column(nullable = false)
    private String metricName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ComparisonOperator operator;

    @Column(nullable = false)
    private double threshold;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Severity severity;

    @Column(nullable = false)
    private boolean enabled;

    @Column(nullable = false)
    private boolean deleted;

    @Column(nullable = false)
    private long version;

    /** For tests. */
    public RuleProjection(UUID ruleId, UUID deviceId, String metricName, ComparisonOperator operator,
                          double threshold, Severity severity) {
        this.ruleId = ruleId;
        this.deviceId = deviceId;
        this.metricName = metricName;
        this.operator = operator;
        this.threshold = threshold;
        this.severity = severity;
        this.enabled = true;
    }

    public boolean isViolatedBy(double value) {
        return operator.isViolatedBy(value, threshold);
    }

}
