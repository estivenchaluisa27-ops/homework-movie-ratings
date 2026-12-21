package dev.jpap.cinema_booking_cqrs.infrastructure.web.administration;

import dev.jpap.cinema_booking_cqrs.infrastructure.configuration.SynchronizationProperties;
import dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.ondemand.ReadModelRebuildSummary;
import dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.ondemand.ReadModelRebuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/administration")
class SynchronizationAdministrationController {

	private final ReadModelRebuilder readModelRebuilder;
	private final SynchronizationProperties synchronizationProperties;

	SynchronizationAdministrationController(
			ReadModelRebuilder readModelRebuilder, SynchronizationProperties synchronizationProperties) {
		this.readModelRebuilder = readModelRebuilder;
		this.synchronizationProperties = synchronizationProperties;
	}

	@GetMapping("/synchronization/status")
	SynchronizationStatusResponse findSynchronizationStatus() {
		return new SynchronizationStatusResponse(
				synchronizationProperties.mode(),
				synchronizationProperties.eventual().artificialDelay().toMillis(),
				synchronizationProperties.boxOfficeReport().cron(),
				synchronizationProperties.movieRatingRanking().cron());
	}

	@PostMapping("/read-models/rebuild")
	ReadModelRebuildSummary rebuildReadModels() {
		return readModelRebuilder.rebuild();
	}

}
