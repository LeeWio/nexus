package space.nebula.nexus.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import space.nebula.nexus.common.ApiResponse;
import space.nebula.nexus.payload.FitnessJournal;
import space.nebula.nexus.service.FitnessJournalService;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/admin/fitness-journal")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Fitness Journal")
public class AdminFitnessJournalController {

	private final FitnessJournalService service;

	@GetMapping
	public ResponseEntity<ApiResponse<FitnessJournal>> getAdminFitnessJournal() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(service.read(true)));
	}

	@PostMapping("/measurements")
	public ResponseEntity<ApiResponse<Void>> addMeasurement(@Valid @RequestBody FitnessJournal.Measurement entry) {
		try {
			service.addMeasurement(entry);
			return ResponseEntity.ok(ApiResponse.success());
		} catch (DuplicateKeyException exception) {
			return ResponseEntity.status(HttpStatus.CONFLICT)
					.body(ApiResponse.error(409, "A measurement already exists for this date"));
		}
	}

	@PutMapping("/workouts")
	public ApiResponse<Void> saveWorkout(@Valid @RequestBody FitnessJournal.Workout entry) {
		service.saveWorkout(entry);
		return ApiResponse.success();
	}

	@PatchMapping("/workouts/{date}/check-in")
	public ResponseEntity<ApiResponse<Void>> checkIn(@PathVariable LocalDate date) {
		if (service.checkIn(date)) {
			return ResponseEntity.ok(ApiResponse.success());
		}
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(ApiResponse.error(409, "No scheduled workout is available to check in"));
	}

	@PostMapping("/import")
	public ApiResponse<Void> importFitnessJournal(@Valid @RequestBody FitnessJournal.Import entries) {
		service.importJournal(entries);
		return ApiResponse.success();
	}
}
