package space.nebula.nexus.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import space.nebula.nexus.entity.Category;
import space.nebula.nexus.entity.User;
import space.nebula.nexus.enums.PostStatus;
import space.nebula.nexus.enums.UserStatus;
import space.nebula.nexus.payload.request.PostRequest;
import space.nebula.nexus.repository.CategoryRepository;
import space.nebula.nexus.repository.UserRepository;
import space.nebula.nexus.repository.search.PostSearchRepository;
import space.nebula.nexus.service.IInteractionService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.HashSet;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = {space.nebula.nexus.config.MockRedisConfig.class,
		space.nebula.nexus.config.MockRabbitMQConfig.class})
@org.springframework.test.context.ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
public class PostControllerIntegrationTest {

	@MockitoBean
	private PostSearchRepository postSearchRepository;

	@MockitoBean
	private IInteractionService interactionService;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private UserRepository userRepository;

	private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

	private Long categoryId;

	@BeforeEach
	public void setup() {
		// Create a test user
		if (userRepository.findByUsername("admin").isEmpty()) {
			User admin = new User();
			admin.setUsername("admin");
			admin.setPassword("password");
			admin.setEmail("admin@example.com");
			admin.setStatus(UserStatus.ACTIVE);
			userRepository.save(admin);
		}

		// Create a test category
		Category category = new Category();
		category.setName("Test Category");
		category.setSlug("test-category");
		category = categoryRepository.save(category);
		categoryId = category.getId();
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	public void testCreateAndGetPost() throws Exception {
		PostRequest request = new PostRequest("Test Post Title", "test-post-slug", null, "mesh-aurora",
				"Summary of test post", "Content of test post", null, PostStatus.PUBLISHED, false, categoryId, null,
				null, null, new HashSet<>());

		// 1. Bearer-authenticated API writes must not require a cookie CSRF token.
		mockMvc.perform(post("/api/v1/admin/posts").contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(request))).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.title").value("Test Post Title"))
				.andExpect(jsonPath("$.data.slug").value("test-post-slug"))
				.andExpect(jsonPath("$.data.shaderPreset").value("mesh-aurora"));

		// 2. Get Public Posts. Page indexes are zero-based.
		mockMvc.perform(get("/api/v1/public/blog/posts").param("page", "0").param("size", "10"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.list").isArray())
				.andExpect(jsonPath("$.data.list[0].shaderPreset").value("mesh-aurora"));
		mockMvc.perform(get("/api/v1/public/blog/posts/digest").param("page", "0").param("size", "10"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.list[0].shaderPreset").value("mesh-aurora"));

		// 3. Get curated prominent posts without forcing the frontend to page through
		// all posts.
		mockMvc.perform(get("/api/v1/public/blog/posts/featured").param("page", "1").param("size", "10"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.list").isArray());

		// 4. Get archive and facet metadata for browse surfaces.
		mockMvc.perform(get("/api/v1/public/blog/archive").param("page", "1").param("size", "10"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.list").isArray());
		mockMvc.perform(get("/api/v1/public/blog/facets")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalPublishedCount").isNumber())
				.andExpect(jsonPath("$.data.categories").isArray()).andExpect(jsonPath("$.data.tags").isArray())
				.andExpect(jsonPath("$.data.archives").isArray()).andExpect(jsonPath("$.data.contentTypes").isArray());
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	void publishedEntryContextHasAnIndependentSaveAndCanBeCleared() throws Exception {
		PostRequest request = new PostRequest("Published entry context", "published-entry-context", null, null,
				"Summary", "Original content", null, PostStatus.PUBLISHED, false, categoryId, null, null, null, null);
		var created = objectMapper.readTree(mockMvc
				.perform(post("/api/v1/admin/posts").contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(request)))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
		String endpoint = "/api/v1/admin/posts/" + created.get("id").asLong() + "/entry-context";
		String publicEndpoint = "/api/v1/public/blog/posts/published-entry-context";

		mockMvc.perform(patch(endpoint).contentType(MediaType.APPLICATION_JSON).content("""
				{"mood":"CALM","place":{"precision":"CITY","label":"上海市","adcode":"310104"},
				 "weather":{"source":"MANUAL","condition":"微雨","temperatureC":13}}
				""")).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PUBLISHED"))
				.andExpect(jsonPath("$.data.publishedAt").value(created.get("publishedAt").asText()))
				.andExpect(jsonPath("$.data.content").value("Original content"));

		mockMvc.perform(get(publicEndpoint)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.entryContext.mood").value("CALM"))
				.andExpect(jsonPath("$.data.entryContext.place.label").value("上海市"))
				.andExpect(jsonPath("$.data.entryContext.place.adcode").value("310000"))
				.andExpect(jsonPath("$.data.entryContext.weather.temperatureC").value(13));

		mockMvc.perform(patch(endpoint).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk());
		mockMvc.perform(get(publicEndpoint)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.entryContext.place").doesNotExist())
				.andExpect(jsonPath("$.data.entryContext.weather").doesNotExist());
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	public void testPublicPostsCanBeFilteredByDisplayedAuthorName() throws Exception {
		User admin = userRepository.findByUsername("admin").orElseThrow();
		admin.setNickname("Pen Name");
		userRepository.save(admin);

		PostRequest request = new PostRequest("Author-filtered post", "author-filtered-post", null, null, "Summary",
				"Content", null, PostStatus.PUBLISHED, false, categoryId, null, null, null, null);
		mockMvc.perform(post("/api/v1/admin/posts").contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(request))).andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/public/blog/posts").param("authorName", "  pen name  ")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.total").value(1))
				.andExpect(jsonPath("$.data.list[0].title").value("Author-filtered post"));

		mockMvc.perform(get("/api/v1/public/blog/posts/digest").param("authorName", "pen name"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1))
				.andExpect(jsonPath("$.data.list[0].title").value("Author-filtered post"));

		mockMvc.perform(get("/api/v1/public/blog/posts/digest").param("authorName", "admin")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.total").value(0));

		admin.setNickname(null);
		userRepository.saveAndFlush(admin);

		mockMvc.perform(get("/api/v1/public/blog/posts").param("authorName", " ADMIN ")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.total").value(1))
				.andExpect(jsonPath("$.data.list[0].title").value("Author-filtered post"));

		mockMvc.perform(get("/api/v1/public/blog/posts/digest").param("authorName", "Admin")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.total").value(1));
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	public void testUpdatePost() throws Exception {
		PostRequest createRequest = new PostRequest("Original Title", "original-slug", null, null, "Summary", "Content",
				null, PostStatus.DRAFT, false, categoryId, null, null, null, null);

		String response = mockMvc
				.perform(post("/api/v1/admin/posts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(createRequest)))
				.andReturn().getResponse().getContentAsString();

		Long postId = objectMapper.readTree(response).get("data").get("id").asLong();

		PostRequest updateRequest = new PostRequest("Updated Title", "updated-slug", null, null, "Updated Summary",
				"Updated Content", null, PostStatus.PUBLISHED, true, categoryId, null, null, null, null);

		mockMvc.perform(put("/api/v1/admin/posts/" + postId).with(csrf()).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(updateRequest))).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.title").value("Updated Title"))
				.andExpect(jsonPath("$.data.isFeatured").value(true));
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	public void testRevisionTimelineDetailRestoreAndStaleWriteProtection() throws Exception {
		PostRequest initialRequest = new PostRequest("Revision source", "revision-source", null, null,
				"Original summary", "Original content", null, PostStatus.DRAFT, false, categoryId, null, null, null,
				null);
		String created = mockMvc
				.perform(post("/api/v1/admin/posts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(initialRequest)))
				.andReturn().getResponse().getContentAsString();
		Long postId = objectMapper.readTree(created).get("data").get("id").asLong();

		String firstTimeline = mockMvc.perform(get("/api/v1/admin/posts/" + postId + "/revisions/summary"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data[0].versionNumber").value(1)).andReturn()
				.getResponse().getContentAsString();
		Long firstRevisionId = objectMapper.readTree(firstTimeline).get("data").get(0).get("id").asLong();

		PostRequest updatedRequest = new PostRequest("Revision source updated", "revision-source", null, null,
				"Updated summary", "Updated content", null, PostStatus.DRAFT, false, categoryId, null, null, null,
				null);
		mockMvc.perform(put("/api/v1/admin/posts/" + postId).with(csrf()).header("If-Match", "\"revision-1\"")
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(updatedRequest)))
				.andExpect(status().isOk());

		mockMvc.perform(put("/api/v1/admin/posts/" + postId).with(csrf()).header("If-Match", "revision-1")
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(updatedRequest)))
				.andExpect(status().isConflict());

		mockMvc.perform(get("/api/v1/admin/posts/" + postId + "/revisions/" + firstRevisionId))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.snapshot.content").value("Original content"));

		mockMvc.perform(post("/api/v1/admin/posts/" + postId + "/revisions/" + firstRevisionId + "/revert").with(csrf())
				.header("If-Match", "revision-2")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content").value("Original content"));

		mockMvc.perform(get("/api/v1/admin/posts/" + postId + "/revisions/summary")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].revisionKind").value("RESTORED"));
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	public void testCopyAndBatchDeletePosts() throws Exception {
		PostRequest createRequest = new PostRequest("Copy Source", "copy-source", null, "mesh-aurora", "Summary",
				"Content", null, PostStatus.DRAFT, false, categoryId, null, null, null, null);
		String created = mockMvc
				.perform(post("/api/v1/admin/posts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(createRequest)))
				.andReturn().getResponse().getContentAsString();
		Long sourceId = objectMapper.readTree(created).get("data").get("id").asLong();

		String copied = mockMvc.perform(post("/api/v1/admin/posts/" + sourceId + "/copy").with(csrf()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("Copy Source (Copy)"))
				.andExpect(jsonPath("$.data.status").value("DRAFT"))
				.andExpect(jsonPath("$.data.shaderPreset").value("mesh-aurora")).andReturn().getResponse()
				.getContentAsString();
		Long copiedId = objectMapper.readTree(copied).get("data").get("id").asLong();

		mockMvc.perform(delete("/api/v1/admin/posts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"ids\":[" + sourceId + "," + copiedId + "]}")).andExpect(status().isOk());
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	public void testCompleteEditorialLifecycle() throws Exception {
		PostRequest createRequest = new PostRequest("Lifecycle Post", "lifecycle-post", null, null, "Summary",
				"Content", null, PostStatus.DRAFT, false, categoryId, null, null, null, null);
		String response = mockMvc
				.perform(post("/api/v1/admin/posts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(createRequest)))
				.andReturn().getResponse().getContentAsString();
		Long postId = objectMapper.readTree(response).get("data").get("id").asLong();

		mockMvc.perform(post("/api/v1/admin/posts/" + postId + "/submit").with(csrf())).andExpect(status().isOk());
		mockMvc.perform(post("/api/v1/admin/posts/" + postId + "/withdraw").with(csrf())).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/posts/" + postId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("DRAFT"));

		mockMvc.perform(post("/api/v1/admin/posts/" + postId + "/submit").with(csrf())).andExpect(status().isOk());
		mockMvc.perform(post("/api/v1/admin/posts/" + postId + "/review").with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"approved\":true,\"reviewComment\":null}"))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/v1/admin/posts/" + postId + "/archive").with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Requires substantial revision\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/posts/" + postId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ARCHIVED"))
				.andExpect(jsonPath("$.data.archiveReason").value("Requires substantial revision"))
				.andExpect(jsonPath("$.data.archivedByName").value("admin"));

		mockMvc.perform(get("/api/v1/public/blog/posts/lifecycle-post")).andExpect(status().isForbidden());

		mockMvc.perform(post("/api/v1/admin/posts/" + postId + "/restore").with(csrf())).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/posts/" + postId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("DRAFT"))
				.andExpect(jsonPath("$.data.archiveReason").doesNotExist())
				.andExpect(jsonPath("$.data.publishedAt").doesNotExist());
	}

	@Autowired
	private space.nebula.nexus.repository.FileRepository files;

	private long addAudio(String name) {
		var file = new space.nebula.nexus.entity.FileMetadata();
		file.setFileName(name);
		file.setFileUrl("/files/" + name);
		file.setOriginalName(name);
		file.setFileSize(123L);
		file.setFileType("audio/mpeg");
		return files.saveAndFlush(file).getId();
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	void musicIsOrderedValidatedAndRemovable() throws Exception {
		long first = addAudio("first.mp3");
		long second = addAudio("second.mp3");
		String music = """
				{"autoplay":true,"tracks":[{"fileId":%d,"src":"/files/second.mp3"},{"fileId":%d,"src":"/files/first.mp3"}]}
				"""
				.formatted(second, first);
		String body = """
				{"title":"Music","slug":"music-check","status":"PUBLISHED","content":"Hello","music":%s}
				""";
		var endpoint = "/api/v1/admin/posts";
		mockMvc.perform(post(endpoint).contentType(MediaType.APPLICATION_JSON)
				.content(body.formatted(music.replace("/files/first.mp3", "https://example.invalid/a.mp3"))))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post(endpoint).contentType(MediaType.APPLICATION_JSON)
				.content(body.formatted(music.replace("\"fileId\":" + first + ",", ""))))
				.andExpect(status().isBadRequest());
		var response = mockMvc
				.perform(post(endpoint).contentType(MediaType.APPLICATION_JSON).content(body.formatted(music)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.music.tracks[0].fileId").value(second))
				.andReturn().getResponse();
		var id = objectMapper.readTree(response.getContentAsString()).at("/data/id").asLong();
		mockMvc.perform(put(endpoint + "/" + id).contentType(MediaType.APPLICATION_JSON)
				.content(body.replace(",\"music\":%s", "").replace("Hello", "Older editor"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.music.tracks[0].fileId").value(second))
				.andExpect(jsonPath("$.data.music.tracks[1].fileId").value(first));
		mockMvc.perform(
				put(endpoint + "/" + id).contentType(MediaType.APPLICATION_JSON).content(body.formatted("null")))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.music").doesNotExist());
		mockMvc.perform(get(endpoint + "/" + id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.music").doesNotExist());
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	void homeMusicOnlyContainsTheSelectedLibraryTracks() throws Exception {
		long first = addAudio("one.mp3");
		long second = addAudio("two.mp3");
		mockMvc.perform(get("/api/v1/admin/music")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.total").value(2));
		mockMvc.perform(put("/api/v1/admin/music/" + second).contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"Garden","artist":"Artist","lyrics":"[00:01]Garden"}
				""")).andExpect(status().isOk());
		String endpoint = "/api/v1/admin/music/home";
		mockMvc.perform(put(endpoint).contentType(MediaType.APPLICATION_JSON).content("[" + second + "," + first + "]"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/public/music/home")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].title").value("Garden"))
				.andExpect(jsonPath("$.data[1].fileId").value(first));
		mockMvc.perform(get("/api/v1/public/music/lyrics/two.mp3")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data").value("[00:01]Garden"));
		mockMvc.perform(put(endpoint).contentType(MediaType.APPLICATION_JSON).content("[]")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data").isEmpty());
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	void searchUsesOnlyNamesAndTagsAndPaginatesInStableOrder() throws Exception {
		String path = "/api/v1/admin/music";
		long first = addAudio("Original.mp3");
		mockMvc.perform(put(path + "/" + first).contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"月亮","artist":"Nina","album":"Garden","lyrics":"OnlyLyricsWord","peaks":[0.42]}
				""")).andExpect(status().isOk());
		for (String term : java.util.List.of("Original", "月亮", "NINA", "garden"))
			mockMvc.perform(get(path).param("keyword", term)).andExpect(status().isOk())
					.andExpect(jsonPath("$.data.total").value(1));
		for (String term : java.util.List.of("OnlyLyricsWord", "0.42", "peaks"))
			mockMvc.perform(get(path).param("keyword", term)).andExpect(status().isOk())
					.andExpect(jsonPath("$.data.total").value(0));
		for (int i = 0; i < 12; i++)
			addAudio("other" + i + ".mp3");
		mockMvc.perform(get(path).param("page", "1")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalPages").value(2))
				.andExpect(jsonPath("$.data.list[0].track.fileId").value(first));
	}

	@Test
	@WithMockUser(username = "admin", roles = {"ADMIN"})
	void onlyPendingCoversCanBeCompletedAndStaleWritesFail() throws Exception {
		String path = "/api/v1/admin/music/" + addAudio("record.mp3");
		long coverId = addAudio("art.png");
		var image = files.findById(coverId).orElseThrow();
		image.setFileType("image/png");
		files.flush();
		String retry = "{\"title\":\"Tags\",\"coverId\":" + coverId + "}";
		mockMvc.perform(put(path).param("initializeOnly", "true").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"Original","coverPending":true,"lyrics":"Keep me"}
				""")).andExpect(status().isOk()).andExpect(jsonPath("$.data.coverPending").value(true));
		mockMvc.perform(
				put(path).param("initializeOnly", "true").contentType(MediaType.APPLICATION_JSON).content(retry))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.track.title").value("Original"))
				.andExpect(jsonPath("$.data.lyrics").value("Keep me"))
				.andExpect(jsonPath("$.data.coverId").value(coverId));
		mockMvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Manual\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(
				put(path).param("initializeOnly", "true").contentType(MediaType.APPLICATION_JSON).content(retry))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.track.title").value("Manual"))
				.andExpect(jsonPath("$.data.coverId").doesNotExist());
		mockMvc.perform(put(path).param("expectedVersion", "0").contentType(MediaType.APPLICATION_JSON).content(retry))
				.andExpect(status().isConflict());
	}
}
