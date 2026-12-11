package space.nebula.nexus.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import space.nebula.nexus.common.ApiResponse;
import space.nebula.nexus.integration.amap.AmapEntryContextClient;
import space.nebula.nexus.integration.amap.AmapEntryContextClient.Lookup;
import space.nebula.nexus.integration.amap.AmapEntryContextClient.PlaceResult;
import space.nebula.nexus.payload.EntryContext.Weather;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/entry-context")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class AdminEntryContextController {

	private final AmapEntryContextClient amap;

	@GetMapping("/places")
	public ApiResponse<Lookup<List<PlaceResult>>> search(@RequestParam @NotBlank @Size(min = 2, max = 100) String query,
			@RequestParam(required = false) @Size(max = 40) String region) {
		return ApiResponse.success(amap.search(query.strip(), region == null ? "" : region.strip()));
	}

	@GetMapping("/weather")
	public ApiResponse<Lookup<Weather>> weather(@RequestParam @Pattern(regexp = "[0-9]{6}") String adcode) {
		return ApiResponse.success(amap.weather(adcode));
	}
}
