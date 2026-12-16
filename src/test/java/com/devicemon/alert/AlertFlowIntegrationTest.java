package com.devicemon.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.devicemon.alert.entity.AlertInstance;
import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.alert.enums.CloseReason;
import com.devicemon.alert.repository.AlertInstanceRepository;
import com.devicemon.common.kafka.EventJson;
import com.devicemon.events.ComparisonOperator;
import com.devicemon.events.DeviceSnapshotEvent;
import com.devicemon.events.DeviceStatus;
import com.devicemon.events.MetricReceivedEvent;
import com.devicemon.events.RuleSnapshotEvent;
import com.devicemon.events.Severity;
import com.devicemon.events.Topics;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/**
 * The exact scenario from the task statement, through real Kafka and PostgreSQL:
 * rule "temperature > 80 HIGH", reading 87.3 opens an alert, reading 75.0 closes it.
 */
@SpringBootTest
@Testcontainers
class AlertFlowIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.8.0");

    @DynamicPropertySource
    static void kafkaProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    /** Create upstream topics before listeners subscribe (in prod they are owned by other services / IaC). */
    @TestConfiguration
    static class UpstreamTopics {
        @Bean NewTopic devices() { return TopicBuilder.name(Topics.DEVICE_EVENTS).partitions(1).build(); }
        @Bean NewTopic rules() { return TopicBuilder.name(Topics.RULE_EVENTS).partitions(1).build(); }
        @Bean NewTopic metrics() { return TopicBuilder.name(Topics.METRICS_RAW).partitions(3).build(); }
    }

    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired EventJson json;
    @Autowired AlertInstanceRepository alerts;

    @Test
    void opensAndAutoClosesAlert() {
        UUID deviceId = UUID.randomUUID();
        UUID ruleId = UUID.randomUUID();
        Instant t0 = Instant.parse("2026-03-20T10:15:00Z");

        send(Topics.DEVICE_EVENTS, deviceId, new DeviceSnapshotEvent(UUID.randomUUID(), deviceId, 0,
                "Warehouse-A Temp Sensor", "SENSOR", DeviceStatus.ACTIVE, UUID.randomUUID(), Set.of(), t0));
        send(Topics.RULE_EVENTS, ruleId, new RuleSnapshotEvent(UUID.randomUUID(), ruleId, 0, deviceId,
                "temperature", ComparisonOperator.GREATER_THAN, 80.0, Severity.HIGH, true, false, t0));
        // Projections are consumed on other topics; give them a moment before metrics flow.
        await().atMost(Duration.ofSeconds(30)).pollDelay(Duration.ofSeconds(2)).until(() -> true);

        send(Topics.METRICS_RAW, deviceId, metric(deviceId, 87.3, t0.plusSeconds(1)));

        AlertInstance opened = await().atMost(Duration.ofSeconds(30))
                .until(() -> alerts.findByRuleIdAndStatus(ruleId, AlertStatus.OPEN).orElse(null),
                        a -> a != null);
        assertThat(opened.getTriggerValue()).isEqualTo(87.3);
        assertThat(opened.getSeverity()).isEqualTo(Severity.HIGH);

        // A late reading (same measuredAt as one already evaluated) is ignored, not double-counted.
        send(Topics.METRICS_RAW, deviceId, metric(deviceId, 90.0, t0.plusSeconds(1)));
        send(Topics.METRICS_RAW, deviceId, metric(deviceId, 75.0, t0.plusSeconds(2)));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<AlertInstance> all = alerts.findAll().stream()
                    .filter(a -> a.getRuleId().equals(ruleId)).toList();
            assertThat(all).hasSize(1);
            assertThat(all.getFirst().getStatus()).isEqualTo(AlertStatus.CLOSED);
            assertThat(all.getFirst().getCloseReason()).isEqualTo(CloseReason.RECOVERED);
            assertThat(all.getFirst().getCloseValue()).isEqualTo(75.0);
        });
    }

    private void send(String topic, UUID key, Object event) {
        kafkaTemplate.send(topic, key.toString(), json.write(event)).join();
    }

    private static MetricReceivedEvent metric(UUID deviceId, double value, Instant measuredAt) {
        return new MetricReceivedEvent(UUID.randomUUID(), deviceId, "temperature", value, measuredAt, Instant.now());
    }
}
