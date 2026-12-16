package space.nebula.nexus.controller;

import org.junit.jupiter.api.Test;
import space.nebula.nexus.common.exception.BusinessException;
import space.nebula.nexus.service.IGitHubService;

import java.time.YearMonth;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PublicGitHubControllerTest {
	private final IGitHubService service = mock(IGitHubService.class);
	private final PublicGitHubController controller = new PublicGitHubController(service);
	private final YearMonth current = YearMonth.now(ZoneOffset.UTC);

	@Test
	void acceptsDefaultAndHistoricalMonths() {
		controller.retrieveActivity(null);
		controller.retrieveActivity(current.minusMonths(12).toString());
		verify(service).retrieveActivity(current);
		verify(service).retrieveActivity(current.minusMonths(12));
	}

	@Test
	void rejectsInvalidMonthsBeforeCallingGithub() {
		for (String value : new String[]{"", "2026-13", "2026-3", current.plusMonths(1).toString(),
				current.minusMonths(14).toString()}) {
			assertThrows(BusinessException.class, () -> controller.retrieveActivity(value));
		}
		verifyNoInteractions(service);
	}
}
