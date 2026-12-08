package space.nebula.nexus.service.market;

import java.nio.charset.Charset;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import lombok.RequiredArgsConstructor;
import space.nebula.nexus.config.MarketProperties;

/**
 * Loads the configured index quote batch. Callers own caching and fallback.
 */
@Component
@RequiredArgsConstructor
public class MarketQuoteGateway {

	private static final Charset GBK = Charset.forName("GBK");
	private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
			+ "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

	private final RestClient restClient;
	private final MarketProperties marketProperties;

	public String fetchQuotes(List<MarketProperties.IndexConfig> indices) {
		String quoteKeys = indices.stream().map(MarketProperties.IndexConfig::resolvedQuoteKey)
				.collect(Collectors.joining(","));
		String quoteUrl = marketProperties.getUrls().resolvedQuoteUrl() + quoteKeys;
		byte[] responseBytes = restClient.get().uri(quoteUrl).header("Referer", "https://gu.qq.com")
				.header("User-Agent", USER_AGENT).retrieve().body(byte[].class);
		if (responseBytes == null) {
			return "";
		}
		return new String(responseBytes, GBK);
	}
}
