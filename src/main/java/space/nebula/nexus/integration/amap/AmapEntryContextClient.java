package space.nebula.nexus.integration.amap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import space.nebula.nexus.payload.EntryContext.Weather;
import space.nebula.nexus.payload.EntryContext.WeatherSource;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class AmapEntryContextClient {

	private static final Set<String> MUNICIPALITIES = Set.of("北京市", "上海市", "天津市", "重庆市");

	private final RestClient client;
	private final String key;

	@Autowired
	public AmapEntryContextClient(@Value("${AMAP_WEB_SERVICE_KEY:}") String key) {
		this(buildClient(), key);
	}

	AmapEntryContextClient(RestClient client, String key) {
		this.client = client;
		this.key = key;
	}

	private static RestClient buildClient() {
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(2500);
		factory.setReadTimeout(3500);
		return RestClient.builder().baseUrl("https://restapi.amap.com").requestFactory(factory).build();
	}

	public Lookup<List<PlaceResult>> search(String query, String region) {
		if (key.isBlank()) {
			return new Lookup<>(false, List.of());
		}
		try {
			JsonNode body = client.get().uri(builder -> {
				builder.path("/v5/place/text").queryParam("key", "{key}").queryParam("keywords", "{query}")
						.queryParam("page_size", 10);
				if (!region.isBlank()) {
					builder.queryParam("region", "{region}");
				}
				return builder.build(java.util.Map.of("key", key, "query", query, "region", region));
			}).retrieve().body(JsonNode.class);
			if (!succeeded(body)) {
				return new Lookup<>(false, List.of());
			}
			List<PlaceResult> places = new ArrayList<>();
			for (JsonNode poi : body.path("pois")) {
				String name = string(poi, "name");
				String id = string(poi, "id");
				String adcode = string(poi, "adcode");
				String city = string(poi, "cityname");
				String province = string(poi, "pname");
				if (MUNICIPALITIES.contains(province)) {
					city = province;
				}
				if (!id.isBlank() && !name.isBlank() && adcode.matches("[0-9]{6}")) {
					places.add(new PlaceResult(id, name, city, string(poi, "adname"), string(poi, "address"), adcode));
				}
			}
			return new Lookup<>(true, places);
		} catch (RestClientException exception) {
			// Do not log upstream exceptions. Their URI can contain the server key.
			return new Lookup<>(false, List.of());
		}
	}

	public Lookup<Weather> weather(String adcode) {
		if (key.isBlank()) {
			return new Lookup<>(false, null);
		}
		try {
			JsonNode body = client.get()
					.uri(builder -> builder.path("/v3/weather/weatherInfo").queryParam("key", "{key}")
							.queryParam("city", "{adcode}").queryParam("extensions", "base").build(key, adcode))
					.retrieve().body(JsonNode.class);
			JsonNode live = succeeded(body) ? body.path("lives").path(0) : null;
			if (live == null || live.isMissingNode()) {
				return new Lookup<>(false, null);
			}
			String condition = string(live, "weather");
			String observedAt = string(live, "reporttime");
			String temperature = string(live, "temperature");
			Integer degrees = temperature.matches("-?[0-9]{1,3}") ? Integer.valueOf(temperature) : null;
			if (condition.isBlank() || condition.length() > 40
					|| !observedAt.matches("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}")) {
				return new Lookup<>(false, null);
			}
			if (degrees != null && (degrees < -100 || degrees > 80)) {
				degrees = null;
			}
			return new Lookup<>(true, new Weather(condition, degrees, WeatherSource.AMAP, observedAt));
		} catch (RestClientException exception) {
			return new Lookup<>(false, null);
		}
	}

	private boolean succeeded(JsonNode body) {
		return body != null && "1".equals(string(body, "status"));
	}

	private String string(JsonNode node, String field) {
		return node.path(field).asText("").strip();
	}

	public record Lookup<T>(boolean available, T result) {
	}

	public record PlaceResult(String id, String name, String city, String district, String address, String adcode) {
	}
}
