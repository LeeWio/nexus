package space.nebula.nexus.payload.request;

import jakarta.validation.Valid;
import space.nebula.nexus.payload.EntryContext;
import space.nebula.nexus.payload.ArticleMusic;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import space.nebula.nexus.common.validator.annotation.Slug;
import space.nebula.nexus.enums.PostContentType;
import space.nebula.nexus.enums.PostStatus;

import java.util.Set;
import java.util.Map;

/**
 * Post request payload using Java 21 Record.
 */
@Schema(description = "Request body for creating or updating a blog post")
public record PostRequest(
		@Schema(description = "Title of the post", example = "Getting Started with Spring Boot 3") @NotBlank(message = "Title is required") @Size(max = 200) String title,

		@Schema(description = "SEO friendly URL slug", example = "spring-boot-3-intro") @Slug @Size(max = 200) String slug,

		@Schema(description = "Full URL to the cover image") String coverImage,

		@Schema(description = "Selected shader background preset id", example = "mesh-aurora") @Size(max = 64) String shaderPreset,

		@Schema(description = "Short summary/excerpt of the post", example = "A comprehensive guide to the latest Spring Boot version.") @Size(max = 500) String summary,

		@Schema(description = "Main content in JSON or MDX") @NotBlank(message = "Content is required") String content,

		@Schema(description = "Format of the content (JSON, MDX)") PostContentType contentType,

		@Schema(description = "Publishing status", example = "PUBLISHED") @NotNull(message = "Status is required") PostStatus status,

		@Schema(description = "Whether the post is highlighted/pinned", example = "false") Boolean isFeatured,

		@Schema(description = "ID of the category this post belongs to", example = "1") Long categoryId,

		@Schema(description = "ID of the series this post belongs to", example = "1") Long seriesId,

		@Schema(description = "Ordering index within the series", example = "1") Integer seriesOrder,

		@Schema(description = "ID of the parent post for Wiki hierarchy", example = "100") Long parentId,

		@Schema(description = "Set of tag IDs to associate with this post", example = "[1, 2, 5]") Set<Long> tagIds,

		@Schema(description = "Localized post fields keyed by BCP-47 locale") Map<String, PostTranslationRequest> translations,

		@Valid EntryContext entryContext,

		@Schema(implementation = ArticleMusic.class, description = "Omit to keep the soundtrack or send null to clear it") @Valid @tools.jackson.databind.annotation.JsonDeserialize(using = MusicChange.Reader.class) MusicChange music) {
	public PostRequest {
		if (isFeatured == null)
			isFeatured = false;
	}

	public PostRequest(String title, String slug, String coverImage, String shaderPreset, String summary,
			String content, PostContentType contentType, PostStatus status, Boolean isFeatured, Long categoryId,
			Long seriesId, Integer seriesOrder, Long parentId, Set<Long> tagIds,
			Map<String, PostTranslationRequest> translations) {
		this(title, slug, coverImage, shaderPreset, summary, content, contentType, status, isFeatured, categoryId,
				seriesId, seriesOrder, parentId, tagIds, translations, null, null);
	}

	public PostRequest(String title, String slug, String coverImage, String shaderPreset, String summary,
			String content, PostContentType contentType, PostStatus status, Boolean isFeatured, Long categoryId,
			Long seriesId, Integer seriesOrder, Long parentId, Set<Long> tagIds) {
		this(title, slug, coverImage, shaderPreset, summary, content, contentType, status, isFeatured, categoryId,
				seriesId, seriesOrder, parentId, tagIds, null, null, null);
	}
}
