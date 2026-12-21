package dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.eventual;

import dev.jpap.cinema_booking_cqrs.application.correlation.CorrelationContext;
import dev.jpap.cinema_booking_cqrs.application.projection.ProjectionDispatcher;
import dev.jpap.cinema_booking_cqrs.application.projection.SynchronizationMode;
import dev.jpap.cinema_booking_cqrs.infrastructure.configuration.SynchronizationProperties;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Component
@ConditionalOnProperty(name = "cinema.synchronization.mode", havingValue = "EVENTUAL")
class KafkaDomainEventConsumer {

	private static final Logger SYNCHRONIZATION_LOGGER = LoggerFactory.getLogger("cinema.SYNC");

	private final ProjectionDispatcher projectionDispatcher;
	private final JsonMapper jsonMapper;
	private final Duration artificialDelay;

	KafkaDomainEventConsumer(
			ProjectionDispatcher projectionDispatcher,
			JsonMapper jsonMapper,
			SynchronizationProperties synchronizationProperties) {
		this.projectionDispatcher = projectionDispatcher;
		this.jsonMapper = jsonMapper;
		this.artificialDelay = synchronizationProperties.eventual().artificialDelay();
	}

	@KafkaListener(
			topics = "${cinema.synchronization.eventual.topic}",
			groupId = "${cinema.synchronization.eventual.consumer-group}")
	void projectConsumedEvent(ConsumerRecord<String, String> consumerRecord) throws InterruptedException {
		restoreCorrelationId(consumerRecord);
		try {
			if (artificialDelay.isPositive()) {
				Thread.sleep(artificialDelay);
			}
			dispatchWithoutBlockingThePartition(consumerRecord);
		} finally {
			CorrelationContext.clear();
		}
	}

	private void dispatchWithoutBlockingThePartition(ConsumerRecord<String, String> consumerRecord) {
		try {
			DomainEventEnvelope envelope = jsonMapper.readValue(consumerRecord.value(), DomainEventEnvelope.class);
			projectionDispatcher.dispatch(envelope.unwrap(jsonMapper), SynchronizationMode.EVENTUAL);
		} catch (RuntimeException exception) {
			SYNCHRONIZATION_LOGGER.error(
					"{} partition={} offset={} key={} not projected cause={} "
							+ "action=\"POST /api/administration/read-models/rebuild\"",
					SynchronizationMode.EVENTUAL,
					consumerRecord.partition(),
					consumerRecord.offset(),
					consumerRecord.key(),
					exception.getClass().getSimpleName());
		}
	}

	private static void restoreCorrelationId(ConsumerRecord<String, String> consumerRecord) {
		Header correlationIdHeader =
				consumerRecord.headers().lastHeader(KafkaDomainEventPublisher.CORRELATION_ID_HEADER);
		if (correlationIdHeader != null) {
			CorrelationContext.replaceWith(new String(correlationIdHeader.value(), StandardCharsets.UTF_8));
		}
	}

}
