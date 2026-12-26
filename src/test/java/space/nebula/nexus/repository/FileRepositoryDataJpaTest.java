package space.nebula.nexus.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import space.nebula.nexus.common.storage.StorageProvider;
import space.nebula.nexus.entity.FriendLink;
import space.nebula.nexus.entity.Post;
import space.nebula.nexus.entity.PostEditorDraft;
import space.nebula.nexus.entity.PostSeries;
import space.nebula.nexus.entity.User;
import space.nebula.nexus.enums.PostStatus;
import space.nebula.nexus.enums.PostContentType;
import space.nebula.nexus.payload.response.AssetUsageResponse;
import space.nebula.nexus.service.AssetUsageService;
import space.nebula.nexus.task.AbandonedAssetsCleanupTask;
import space.nebula.nexus.entity.FileMetadata;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false)
@ActiveProfiles("test")
@Import({AssetUsageService.class, AbandonedAssetsCleanupTask.class})
class FileRepositoryDataJpaTest {

	@Autowired
	private FileRepository repository;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PostRepository posts;

	@Autowired
	private PostEditorDraftRepository drafts;

	@Autowired
	private PostSeriesRepository series;

	@Autowired
	private FriendLinkRepository friendLinks;

	@Autowired
	private UserRepository users;

	@Autowired
	private AssetUsageService usage;

	@Autowired
	private AbandonedAssetsCleanupTask cleanup;

	@MockitoBean
	private StorageProvider storageProvider;

	@Test
	void listsAndSearchesOnlyActiveAssets() {
		save("first.pdf", "Report%.pdf", false);
		var newest = save("REPORT%.pdf", "second.pdf", false);
		save("report%deleted.pdf", "Report% old.pdf", true);
		save("other.pdf", "Report draft.pdf", false);

		var firstPage = PageRequest.of(0, 1, Sort.by(Sort.Direction.DESC, "id"));
		assertEquals(3, repository.findByIsDeletedFalse(firstPage).getTotalElements());
		var matching = repository
				.findByIsDeletedFalseAndOriginalNameContainingIgnoreCaseOrIsDeletedFalseAndFileNameContainingIgnoreCase(
						"report%", "report%", firstPage);
		assertEquals(2, matching.getTotalElements());
		assertEquals(newest.getId(), matching.getContent().getFirst().getId());
	}

	@Test
	void articleCoversAndStandaloneThumbnailReferencesSurviveCleanup() {
		var cover = save("protected-cover.png", "Cover", false);
		var thumbnailOwner = save("protected-image.png", "Inline image", false);
		thumbnailOwner.setThumbnailUrl("/files/thumb_protected-image.jpg?version=2");
		var unused = save("unused-asset.png", "Unused", false);
		var now = LocalDateTime.now().minusDays(3);
		repository.saveAndFlush(thumbnailOwner);
		// Persist the cleanup age regardless of whether an earlier test enabled JPA
		// auditing.
		jdbc.update("update sys_file set created_at = ? where id in (?, ?, ?)", java.sql.Timestamp.valueOf(now),
				cover.getId(), thumbnailOwner.getId(), unused.getId());

		var writer = new User();
		writer.setUsername("asset-coverage-writer");
		writer.setEmail("asset-writer@example.test");
		writer.setPassword("test");
		writer.setCreatedAt(now);
		users.save(writer);

		var post = new Post();
		post.setAuthor(writer);
		post.setTitle("Cover-only asset");
		post.setSlug("cover-only-asset");
		post.setCoverImage("/files/" + cover.getFileName());
		post.setContent("![Inline](/files/thumb_protected-image.jpg)");
		post.setContentType(PostContentType.MDX);
		post.setStatus(PostStatus.PUBLISHED);
		post.setCreatedAt(now);
		posts.saveAndFlush(post);

		assertEquals(java.util.List.of(
				new AssetUsageResponse.Location(AssetUsageResponse.Kind.ARTICLE_COVER, post.getId(), post.getTitle())),
				usage.getUsage(cover).locations());
		assertEquals(java.util.List.of(new AssetUsageResponse.Location(AssetUsageResponse.Kind.ARTICLE_CONTENT,
				post.getId(), post.getTitle())), usage.getUsage(thumbnailOwner).locations());
		assertTrue(usage.isInUse(cover));

		cleanup.cleanAbandonedAssets();

		assertTrue(repository.findById(cover.getId()).isPresent());
		assertTrue(repository.findById(thumbnailOwner.getId()).isPresent());
		assertTrue(repository.findById(unused.getId()).isEmpty());
	}

	@Test
	void unpublishedSeriesCoversAndFriendLinkAvatarsSurviveCleanup() {
		var cover = save("series-cover.png", "Series", false);
		var avatar = save("friend-link-avatar.png", "Friend link", false);
		var now = LocalDateTime.now().minusDays(3);
		repository.flush();
		jdbc.update("update sys_file set created_at = ? where id in (?, ?)", java.sql.Timestamp.valueOf(now),
				cover.getId(), avatar.getId());

		var column = new PostSeries();
		column.setName("Draft column");
		column.setSlug("draft-column");
		column.setIsPublished(false);
		column.setCoverImage(cover.getFileUrl());
		column.setCreatedAt(now);
		series.saveAndFlush(column);

		var link = new FriendLink();
		link.setName("Friend");
		link.setUrl("https://friend.example.test");
		link.setIsPublished(false);
		link.setAvatar(avatar.getFileUrl());
		link.setCreatedAt(now);
		friendLinks.saveAndFlush(link);

		assertEquals(java.util.List.of(new AssetUsageResponse.Location(AssetUsageResponse.Kind.SERIES_COVER,
				column.getId(), column.getName())), usage.getUsage(cover).locations());
		assertEquals(java.util.List.of(new AssetUsageResponse.Location(AssetUsageResponse.Kind.FRIEND_LINK_AVATAR,
				link.getId(), link.getName())), usage.getUsage(avatar).locations());
		assertTrue(usage.isInUse(cover));
		assertTrue(usage.isInUse(avatar));

		cleanup.cleanAbandonedAssets();

		assertTrue(repository.findById(cover.getId()).isPresent());
		assertTrue(repository.findById(avatar.getId()).isPresent());
	}

	@Test
	void cleanupSkipsRetainedAssetsAndCurrentDraftThumbnails() {
		var cover = save("old-cover.png", "Old cover", false);
		var inline = save("old-inline.png", "Old inline image", false);
		inline.setThumbnailUrl("/files/old-preview.webp?size=320");
		repository.saveAndFlush(inline);
		var unused = save("never-used.png", "Unused", false);
		var now = LocalDateTime.now().minusDays(3);
		jdbc.update("update sys_file set created_at = ? where id in (?, ?, ?)", java.sql.Timestamp.valueOf(now),
				cover.getId(), inline.getId(), unused.getId());

		var author = new User();
		author.setUsername("draft-asset-writer");
		author.setEmail("draft-asset@example.test");
		author.setPassword("test");
		author.setCreatedAt(now);
		users.save(author);

		cover.setRetainOnCleanup(true);
		repository.saveAndFlush(cover);
		var draft = new PostEditorDraft();
		draft.setUserId(author.getId());
		draft.setIdentifier("new");
		draft.setRevision("draft-token");
		draft.setSavedAt(now);
		draft.setPostData(java.util.Map.of());
		draft.setContent(java.util.Map.of("src", "/files/old-preview.webp"));
		drafts.saveAndFlush(draft);
		assertTrue(usage.getUsage(cover).locations().isEmpty());
		assertFalse(usage.isInUse(cover));
		assertEquals(java.util.List.of(new AssetUsageResponse.Location(AssetUsageResponse.Kind.EDITOR_DRAFT,
				draft.getId(), "#" + draft.getId())), usage.getUsage(inline).locations());
		assertTrue(usage.isInUse(inline));
		assertFalse(usage.isInUse(unused));

		cleanup.cleanAbandonedAssets();

		assertTrue(repository.findById(cover.getId()).isPresent());
		assertTrue(repository.findById(inline.getId()).isPresent());
		assertTrue(repository.findById(unused.getId()).isEmpty());
	}

	private FileMetadata save(String name, String originalName, boolean deleted) {
		var file = new FileMetadata();
		file.setFileName(name);
		file.setOriginalName(originalName);
		file.setFileUrl("/files/" + name);
		file.setFileType("application/pdf");
		file.setFileSize(10L);
		file.setIsDeleted(deleted);
		var time = LocalDateTime.now().minusDays(3);
		file.setCreatedAt(time);
		file.setUpdatedAt(time);
		return repository.save(file);
	}
}
