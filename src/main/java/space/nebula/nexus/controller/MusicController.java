package space.nebula.nexus.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import space.nebula.nexus.common.ApiResponse;
import space.nebula.nexus.payload.ArticleMusic.Track;
import space.nebula.nexus.payload.MusicDetails;
import space.nebula.nexus.payload.response.PageResult;
import space.nebula.nexus.service.MusicService;
import space.nebula.nexus.service.MusicService.Entry;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MusicController {
	private final MusicService music;

	@GetMapping("/public/music/home")
	public ApiResponse<List<Track>> home() {
		return ApiResponse.success(music.home());
	}

	@GetMapping("/public/music/lyrics/{fileName}")
	public ApiResponse<String> lyrics(@PathVariable String fileName) {
		return ApiResponse.success(music.lyrics(fileName));
	}

	@GetMapping("/admin/music")
	@PreAuthorize("hasRole('ADMIN')")
	public ApiResponse<PageResult<Entry>> library(@RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "0") int page) {
		return ApiResponse.success(music.search(keyword, page));
	}

	@PutMapping("/admin/music/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	public ApiResponse<Entry> save(@PathVariable long id, @Valid @RequestBody MusicDetails details,
			@RequestParam(defaultValue = "false") boolean initializeOnly,
			@RequestParam(required = false) Long expectedVersion) {
		return ApiResponse.success(music.save(id, details, initializeOnly, expectedVersion));
	}

	@PutMapping("/admin/music/home")
	@PreAuthorize("hasRole('ADMIN')")
	public ApiResponse<List<Track>> updateHome(@RequestBody List<Long> ids) {
		return ApiResponse.success(music.updateHome(ids));
	}
}
