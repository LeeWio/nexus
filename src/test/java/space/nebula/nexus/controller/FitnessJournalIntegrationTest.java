package space.nebula.nexus.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import space.nebula.nexus.config.MockRabbitMQConfig;
import space.nebula.nexus.config.MockRedisConfig;
import space.nebula.nexus.payload.FitnessJournal;
import space.nebula.nexus.repository.search.PostSearchRepository;
import space.nebula.nexus.service.FitnessJournalService;
import space.nebula.nexus.service.IInteractionService;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = {MockRedisConfig.class, MockRabbitMQConfig.class})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FitnessJournalIntegrationTest {

	private static final String PUBLIC_JOURNAL = "/api/v1/public/fitness-journal";
	private static final String ADMIN_JOURNAL = "/api/v1/admin/fitness-journal";

	@MockitoBean
	private FitnessJournalService service;

	@MockitoBean
	private PostSearchRepository postSearchRepository;

	@MockitoBean
	private IInteractionService interactionService;

	@Autowired
	private MockMvc mvc;

	@Test
	void publicReadsAndAdminChangesHaveSeparatePermissions() throws Exception {
		var emptyJournal = new FitnessJournal(List.of(), List.of());
		when(service.read(false)).thenReturn(emptyJournal);
		when(service.read(true)).thenReturn(emptyJournal);

		mvc.perform(get(PUBLIC_JOURNAL)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.measurements").isEmpty());
		mvc.perform(get(ADMIN_JOURNAL)).andExpect(status().isUnauthorized());
		mvc.perform(get(ADMIN_JOURNAL).with(user("reader").roles("USER"))).andExpect(status().isForbidden());
		mvc.perform(get(ADMIN_JOURNAL).with(user("owner").roles("ADMIN"))).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(post(ADMIN_JOURNAL + "/measurements").with(user("reader").roles("USER"))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"date":"2024-01-01","weight":75}
						""")).andExpect(status().isForbidden());
	}

	@Test
	void adminCannotImportAMeasurementWithoutValues() throws Exception {
		mvc.perform(post(ADMIN_JOURNAL + "/import").with(user("owner").roles("ADMIN"))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"measurements":[{"date":"2024-01-01","note":"empty"}],"workouts":[]}
						""")).andExpect(status().isBadRequest());
	}
}
