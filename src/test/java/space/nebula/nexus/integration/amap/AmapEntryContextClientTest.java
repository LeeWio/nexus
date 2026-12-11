package space.nebula.nexus.integration.amap;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriUtils;
import space.nebula.nexus.payload.EntryContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AmapEntryContextClientTest {

	private final RestClient.Builder builder = RestClient.builder().baseUrl("https://restapi.amap.com");
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final AmapEntryContextClient client = new AmapEntryContextClient(builder.build(), "test-key");

	@Test
	void returnsDistinctBranchesWithTheirAdministrativeArea() {
		server.expect(queryParam("keywords", UriUtils.encode("茶 & 咖啡", java.nio.charset.StandardCharsets.UTF_8)))
				.andExpect(queryParam("region", UriUtils.encode("上海", java.nio.charset.StandardCharsets.UTF_8)))
				.andRespond(withSuccess(
						"""
								{"status":"1","pois":[
								  {"id":"1","name":"茶店","cityname":"上海城区","pname":"上海市","adname":"徐汇区","address":"101号","adcode":"310104"},
								  {"id":"2","name":"茶店","cityname":"上海城区","pname":"上海市","adname":"静安区","address":"202号","adcode":"310106"}
								]}
								""",
						MediaType.APPLICATION_JSON));

		var lookup = client.search("茶 & 咖啡", "上海");
		assertThat(lookup.available()).isTrue();
		assertThat(lookup.result()).extracting(AmapEntryContextClient.PlaceResult::district).containsExactly("徐汇区",
				"静安区");
		assertThat(lookup.result()).extracting(AmapEntryContextClient.PlaceResult::city).containsOnly("上海市");
		server.verify();
	}

	@Test
	void keepsTheReportedWeatherSnapshot() {
		server.expect(queryParam("city", "310104")).andRespond(withSuccess("""
				{"status":"1","lives":[{"weather":"小雨","temperature":"8","reporttime":"2026-12-11 12:45:00"}]}
				""", MediaType.APPLICATION_JSON));
		var lookup = client.weather("310104");

		assertThat(lookup.available()).isTrue();
		assertThat(lookup.result())
				.isEqualTo(new EntryContext.Weather("小雨", 8, EntryContext.WeatherSource.AMAP, "2026-12-11 12:45:00"));
		server.verify();
	}

	@Test
	void returnsUnavailableWithoutExposingProviderErrors() {
		server.expect(queryParam("city", "310104")).andRespond(
				withSuccess("{\"status\":\"0\",\"info\":\"INVALID_USER_KEY\"}", MediaType.APPLICATION_JSON));

		assertThat(client.weather("310104")).isEqualTo(new AmapEntryContextClient.Lookup<>(false, null));
		assertThat(new AmapEntryContextClient(builder.build(), "").search("茶店", ""))
				.isEqualTo(new AmapEntryContextClient.Lookup<>(false, java.util.List.of()));
		server.verify();
	}
}
