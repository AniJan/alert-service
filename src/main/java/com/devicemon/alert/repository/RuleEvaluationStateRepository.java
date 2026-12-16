package com.devicemon.alert.repository;

import com.devicemon.alert.entity.RuleEvaluationState;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RuleEvaluationStateRepository extends JpaRepository<RuleEvaluationState, UUID> {
}
