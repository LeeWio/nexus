package space.nebula.nexus.common.validator;

import cn.hutool.core.lang.Assert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import space.nebula.nexus.common.constant.BusinessCode;
import space.nebula.nexus.common.exception.BusinessException;
import space.nebula.nexus.payload.request.PostRequest;
import space.nebula.nexus.payload.ArticleMusic;
import space.nebula.nexus.entity.FileMetadata;
import java.util.stream.Collectors;
import space.nebula.nexus.repository.CategoryRepository;
import space.nebula.nexus.repository.FileRepository;

/**
 * Specialized validator for blog post business rules.
 */
@Component
@RequiredArgsConstructor
public class PostValidator {
	private static final int MAX_TITLE_LENGTH = 200;
	private static final int MAX_SUMMARY_LENGTH = 500;
	private static final int MAX_CONTENT_LENGTH = 1_000_000;

	private final CategoryRepository categoryRepository;
	private final FileRepository fileRepository;

	/**
	 * Validates the metadata and constraints for creating or updating a post.
	 */
	public ArticleMusic validatePostRequest(PostRequest request) {
		// 1. Content integrity
		Assert.notBlank(request.title(),
				() -> new BusinessException(BusinessCode.BAD_REQUEST, "Post title is required"));
		Assert.notBlank(request.content(),
				() -> new BusinessException(BusinessCode.BAD_REQUEST, "Post content is required"));
		Assert.isTrue(request.title().trim().length() <= MAX_TITLE_LENGTH,
				() -> new BusinessException(BusinessCode.BAD_REQUEST, "Post title must not exceed 200 characters"));
		if (request.summary() != null) {
			Assert.isTrue(request.summary().trim().length() <= MAX_SUMMARY_LENGTH,
					() -> new BusinessException(BusinessCode.BAD_REQUEST,
							"Post summary must not exceed 500 characters"));
		}
		Assert.isTrue(request.content().length() <= MAX_CONTENT_LENGTH,
				() -> new BusinessException(BusinessCode.BAD_REQUEST, "Post content must not exceed 1 MB"));

		// 2. Relation validation
		if (request.categoryId() != null) {
			Assert.isTrue(categoryRepository.existsById(request.categoryId()),
					() -> new BusinessException(BusinessCode.BAD_REQUEST, "Selected category does not exist"));
		}
		var music = request.music() == null ? null : request.music().value();
		if (music == null)
			return null;
		var ids = music.tracks().stream().map(ArticleMusic.Track::fileId).distinct().toList();
		if (ids.contains(null) || ids.isEmpty() || ids.size() != music.tracks().size() || ids.size() > 50)
			throw new BusinessException("Select distinct uploaded audio files");
		var files = fileRepository.findAllById(ids).stream().collect(Collectors.toMap(FileMetadata::getId, f -> f));
		return new ArticleMusic(music.autoplay(), music.tracks().stream().map(track -> {
			var file = files.get(track.fileId());
			if (file == null || Boolean.TRUE.equals(file.getIsDeleted()) || !file.getFileType().startsWith("audio/")
					|| !file.getFileUrl().equals(track.src()))
				throw new BusinessException("Select an uploaded audio file");
			return ArticleMusic.Track.from(file);
		}).toList());
	}
}
