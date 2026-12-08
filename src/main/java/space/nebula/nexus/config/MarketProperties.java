package space.nebula.nexus.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Data
@Configuration
@ConfigurationProperties(prefix = "app.market")
public class MarketProperties {

	private List<IndexConfig> indices;
	private ApiUrls urls;

	@Data
	public static class IndexConfig {
		private String name;
		private String symbol;
		private String hqKey;
		/**
		 * Provider-specific quote key. Falls back to {@link #hqKey} when the quote
		 * provider uses the same identifier.
		 */
		private String quoteKey;
		private MarketType type; // US or CN

		public String resolvedQuoteKey() {
			return quoteKey == null || quoteKey.isBlank() ? hqKey : quoteKey;
		}
	}

	@Data
	public static class ApiUrls {
		private String hq;
		private String quote;
		private String klineCn;
		private String klineUs;
		private String klineUsDaily;

		public String resolvedQuoteUrl() {
			return quote == null || quote.isBlank() ? hq : quote;
		}
	}

	public enum MarketType {
		US, CN
	}
}
