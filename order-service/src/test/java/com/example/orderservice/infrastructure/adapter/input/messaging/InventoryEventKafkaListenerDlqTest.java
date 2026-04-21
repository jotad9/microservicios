package com.example.orderservice.infrastructure.adapter.input.messaging;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import java.time.Duration;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        classes = com.example.orderservice.OrderServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
                "spring.kafka.consumer.auto-offset-reset=earliest"
        }
)
@EmbeddedKafka(partitions = 1, topics = {"inventory-events", "inventory-events.dlq"})
class InventoryEventKafkaListenerDlqTest {

    @Value("${spring.embedded.kafka.brokers}")
    private String embeddedKafkaBrokers;

    @Autowired
    private KafkaTemplate<Object, Object> kafkaTemplate;

    private Consumer<String, String> dlqConsumer;

    @AfterEach
    void tearDown() {
        if (dlqConsumer != null) {
            dlqConsumer.close();
        }
    }

    @Test
    void shouldPublishToDlqWhenInventoryEventIsInvalidJson() {
        String invalidPayload = "mensaje-invalido-para-dlq";

        kafkaTemplate.send("inventory-events", invalidPayload);
        kafkaTemplate.flush();

        Map<String, Object> consumerProps = new HashMap<>();
        consumerProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, embeddedKafkaBrokers);
        consumerProps.put(ConsumerConfig.GROUP_ID_CONFIG, "order-dlq-test-group");
        consumerProps.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, true);
        consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        consumerProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumerProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);

        dlqConsumer = new org.apache.kafka.clients.consumer.KafkaConsumer<>(
                consumerProps,
                new StringDeserializer(),
                new StringDeserializer()
        );
        dlqConsumer.subscribe(List.of("inventory-events.dlq"));

        ConsumerRecord<String, String> dlqRecord = KafkaTestUtils.getSingleRecord(
                dlqConsumer,
                "inventory-events.dlq",
                Duration.ofSeconds(20)
        );

        assertThat(dlqRecord).isNotNull();
        assertThat(dlqRecord.value()).isEqualTo(invalidPayload);
    }
}

