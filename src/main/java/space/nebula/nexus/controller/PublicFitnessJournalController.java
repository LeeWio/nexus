package space.nebula.nexus.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import space.nebula.nexus.common.ApiResponse;
import space.nebula.nexus.payload.FitnessJournal;
import space.nebula.nexus.service.FitnessJournalService;

@RestController
@RequestMapping("/api/v1/public/fitness-journal")
@RequiredArgsConstructor
@Tag(name = "Public Fitness Journal")
public class PublicFitnessJournalController {

	private final FitnessJournalService service;

	@GetMapping
	public ApiResponse<FitnessJournal> getFitnessJournal() {
		return ApiResponse.success(service.read(false));
	}
}
