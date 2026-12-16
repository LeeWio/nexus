package space.nebula.nexus.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import space.nebula.nexus.common.constant.BusinessCode;
import space.nebula.nexus.common.exception.BusinessException;
import space.nebula.nexus.common.ApiResponse;
import space.nebula.nexus.payload.response.GitHubStatsResponse;
import space.nebula.nexus.payload.response.GitHubActivityResponse;
import space.nebula.nexus.service.IGitHubService;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

@Tag(name = "Public GitHub", description = "Public endpoints for GitHub activity and stats")
@RestController
@RequestMapping("/api/v1/public/github")
@RequiredArgsConstructor
public class PublicGitHubController {

	private final IGitHubService githubService;

	@Operation(summary = "Retrieve public GitHub profile statistics", description = "Return the latest synchronized GitHub profile and repository metrics for public profile widgets. Values may be cached between scheduled synchronizations.")
	@GetMapping("/stats")
	public ApiResponse<GitHubStatsResponse> retrieveStats() {
		return ApiResponse.success(githubService.retrieveGlobalStats());
	}

	@Operation(summary = "Retrieve monthly public GitHub activity", description = "Optional month (yyyy-MM) defaults to the current UTC month. The current month includes the rolling contribution calendar. Earlier months return public timeline details only. Cached for an hour.")
	@GetMapping("/activity")
	public ApiResponse<GitHubActivityResponse> retrieveActivity(@RequestParam(required = false) String month) {
		YearMonth current = YearMonth.now(ZoneOffset.UTC);
		YearMonth requested;
		try {
			requested = month == null ? current : YearMonth.parse(month);
		} catch (DateTimeParseException e) {
			throw new BusinessException(BusinessCode.BAD_REQUEST, "Expected month in yyyy-MM format");
		}
		// The first Sunday of the 53-week calendar can fall in an extra partial month.
		if (requested.isAfter(current) || requested.isBefore(current.minusMonths(13))) {
			throw new BusinessException(BusinessCode.BAD_REQUEST, "Month outside the contribution calendar range");
		}
		return ApiResponse.success(githubService.retrieveActivity(requested));
	}
}
