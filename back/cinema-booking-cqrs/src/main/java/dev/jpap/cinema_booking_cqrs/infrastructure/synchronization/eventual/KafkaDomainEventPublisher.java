package dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.eventual;

import dev.jpap.cinema_booking_cqrs.application.correlation.CorrelationContext;
import dev.jpap.cinema_booking_cqrs.domain.port.DomainEventPublisher;
import dev.jpap.cinema_booking_cqrs.domain.shared.DomainEvent;
import dev.jpap.cinema_booking_cqrs.infrastructure.configuration.SynchronizationProperties;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Component
@ConditionalOnProperty(name = "cinema.synchronization.mode", havingValue = "EVENTUAL")
class KafkaDomainEventPublisher implements DomainEventPublisher {

	static final String CORRELATION_ID_HEADER = "correlationId";

	private static final Logger KAFKA_LOGGER = LoggerFactory.getLogger("cinema.KAFKA");

	private final KafkaTemplate<String, String> kafkaTemplate;
	private final JsonMapper jsonMapper;
	private final String topic;

	KafkaDomainEventPublisher(
			KafkaTemplate<String, String> kafkaTemplate,
			JsonMapper jsonMapper,
			SynchronizationProperties synchronizationProperties) {
		this.kafkaTemplate = kafkaTemplate;
		this.jsonMapper = jsonMapper;
		this.topic = synchronizationProperties.eventual().topic();
	}

	@Override
	public void publish(List<DomainEvent> events) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

			@Override
			public void afterCommit() {
				events.forEach(KafkaDomainEventPublisher.this::sendWithoutFailingTheCommand);
			}

		});
	}

	private void sendWithoutFailingTheCommand(DomainEvent event) {
		String eventType = event.getClass().getSimpleName();
		try {
			RecordMetadata recordMetadata = kafkaTemplate.send(composeRecord(event)).join().getRecordMetadata();
			KAFKA_LOGGER.info("published {} key={} partition={} offset={}",
					eventType, DomainEventEnvelope.messageKey(event), recordMetadata.partition(), recordMetadata.offset());
		} catch (RuntimeException exception) {
			KAFKA_LOGGER.error(
					"lost {} event={} aggregate={} cause={} action=\"POST /api/administration/read-models/rebuild\"",
					eventType,
					event.eventId(),
					event.aggregateId(),
					NestedExceptionUtils.getMostSpecificCause(exception).getClass().getSimpleName());
		}
	}

	private ProducerRecord<String, String> composeRecord(DomainEvent event) {
		String correlationId = CorrelationContext.currentCorrelationId();
		String envelopeJson = jsonMapper.writeValueAsString(DomainEventEnvelope.wrap(event, correlationId, jsonMapper));
		ProducerRecord<String, String> producerRecord =
				new ProducerRecord<>(topic, DomainEventEnvelope.messageKey(event), envelopeJson);
		producerRecord.headers().add(CORRELATION_ID_HEADER, correlationId.getBytes(StandardCharsets.UTF_8));
		return producerRecord;
	}

}
