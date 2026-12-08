package space.nebula.nexus.service.market;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import space.nebula.nexus.config.MarketProperties;

/**
 * Parses Tencent quote payloads from {@code qt.gtimg.cn}. US index rows and CN
 * simplified index rows use different field positions.
 */
public final class TencentQuoteParser {

	private static final Pattern QUOTE = Pattern.compile("v_([^=\\s]+)=\"([^\"]*)\"");

	private TencentQuoteParser() {
	}

	public record Quote(BigDecimal current, BigDecimal changePct) {
	}

	public static Optional<Quote> parse(String body, MarketProperties.IndexConfig config) {
		if (body == null || config == null || config.resolvedQuoteKey() == null) {
			return Optional.empty();
		}
		String quoteKey = config.resolvedQuoteKey();
		Matcher matcher = QUOTE.matcher(body);
		while (matcher.find()) {
			if (!quoteKey.equalsIgnoreCase(matcher.group(1))) {
				continue;
			}
			String[] fields = matcher.group(2).split("~", -1);
			return config.getType() == MarketProperties.MarketType.US ? parseUs(fields) : parseCn(fields);
		}
		return Optional.empty();
	}

	private static Optional<Quote> parseUs(String[] fields) {
		if (fields.length <= 32) {
			return Optional.empty();
		}
		return quote(fields[3], fields[32]);
	}

	private static Optional<Quote> parseCn(String[] fields) {
		if (fields.length <= 5) {
			return Optional.empty();
		}
		return quote(fields[3], fields[5]);
	}

	private static Optional<Quote> quote(String currentText, String changePctText) {
		try {
			BigDecimal current = new BigDecimal(currentText).setScale(2, RoundingMode.HALF_UP);
			BigDecimal changePct = new BigDecimal(changePctText).setScale(2, RoundingMode.HALF_UP);
			return Optional.of(new Quote(current, changePct));
		} catch (NumberFormatException | NullPointerException exception) {
			return Optional.empty();
		}
	}
}
