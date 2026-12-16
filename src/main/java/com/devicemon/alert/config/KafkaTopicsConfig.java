package com.devicemon.alert.config;

import com.devicemon.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicsConfig {

    @Bean
    NewTopic alertEventsTopic() {
        return TopicBuilder.name(Topics.ALERT_EVENTS).partitions(6).replicas(1).build();
    }
}
