package space.nebula.nexus.payload.response;

import space.nebula.nexus.payload.EntryContext;
import space.nebula.nexus.payload.ArticleMusic;
import space.nebula.nexus.enums.PostContentType;
import space.nebula.nexus.enums.PostStatus;

import java.util.Set;

/**
 * Immutable post state captured by a revision.
 */
public record PostRevisionSnapshot(String title, String slug, String coverImage, String shaderPreset, String summary,
		String content, PostContentType contentType, PostStatus status, Boolean featured, Long categoryId,
		Set<Long> tagIds, Long seriesId, Integer seriesOrder, Long parentId, EntryContext entryContext,
		ArticleMusic music) {
	public PostRevisionSnapshot(String title, String slug, String coverImage, String shaderPreset, String summary,
			String content, PostContentType contentType, PostStatus status, Boolean featured, Long categoryId,
			Set<Long> tagIds, Long seriesId, Integer seriesOrder, Long parentId) {
		this(title, slug, coverImage, shaderPreset, summary, content, contentType, status, featured, categoryId, tagIds,
				seriesId, seriesOrder, parentId, null, null);
	}
}
