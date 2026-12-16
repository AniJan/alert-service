package com.devicemon.alert.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * High-water mark of the last measurement evaluated per rule. Makes evaluation idempotent
 * (Kafka re-delivery after a crash) and ignores out-of-order readings, which would otherwise
 * re-open an alert that a newer reading already closed.
 */
@Entity
@Table(name = "rule_evaluation_state")
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA
@Getter
public class RuleEvaluationState implements Persistable<UUID> {

    @Id
    private UUID ruleId;

    @Column(nullable = false)
    private Instant lastMeasuredAt;

    @Column(nullable = false)
    private UUID lastMetricId;

    @Column(nullable = false)
    private double lastValue;

    /** Assigned id: tell Spring Data when to INSERT instead of SELECT+merge. */
    @Transient
    @Getter(AccessLevel.NONE)
    private boolean isNew = true;

    public RuleEvaluationState(UUID ruleId) {
        this.ruleId = ruleId;
    }

    public boolean isStale(Instant measuredAt) {
        return lastMeasuredAt != null && !measuredAt.isAfter(lastMeasuredAt);
    }

    public void advance(UUID metricId, Instant measuredAt, double value) {
        this.lastMetricId = metricId;
        this.lastMeasuredAt = measuredAt;
        this.lastValue = value;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return ruleId; }

    @Override
    public boolean isNew() { return isNew; }

}
