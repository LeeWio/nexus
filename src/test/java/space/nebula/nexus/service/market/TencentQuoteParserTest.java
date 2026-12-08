package space.nebula.nexus.service.market;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import space.nebula.nexus.config.MarketProperties;

class TencentQuoteParserTest {

	@Test
	void parsesUsAndCnIndexRows() {
		String body = usRow("us.IXIC", "23826.04", "-1.49") + "\n" + usRow("us.INX", "7222.54", "-1.02") + "\n"
				+ "v_s_sh000001=\"1~上证指数~000001~3632.88~32.26~0.90~381270939\";\n"
				+ "v_s_sz399001=\"51~深证成指~399001~10722.74~123.50~1.17~483306621\";";

		assertQuote(body, ".ixic", "us.IXIC", MarketProperties.MarketType.US, "23826.04", "-1.49");
		assertQuote(body, ".inx", "us.INX", MarketProperties.MarketType.US, "7222.54", "-1.02");
		assertQuote(body, "sh000001", "s_sh000001", MarketProperties.MarketType.CN, "3632.88", "0.90");
		assertQuote(body, "sz399001", "s_sz399001", MarketProperties.MarketType.CN, "10722.74", "1.17");
	}

	@Test
	void ignoresMalformedRow() {
		MarketProperties.IndexConfig config = config("NASDAQ", ".ixic", "us.IXIC", MarketProperties.MarketType.US);
		assertTrue(TencentQuoteParser.parse("v_us.IXIC=\"200~纳斯达克~.IXIC~bad\";", config).isEmpty());
	}

	private static String usRow(String quoteKey, String current, String changePct) {
		String[] fields = new String[33];
		java.util.Arrays.fill(fields, "0");
		fields[3] = current;
		fields[32] = changePct;
		return "v_" + quoteKey + "=\"" + String.join("~", fields) + "\";";
	}

	private static void assertQuote(String body, String symbol, String quoteKey, MarketProperties.MarketType type,
			String current, String changePct) {
		Optional<TencentQuoteParser.Quote> quote = TencentQuoteParser.parse(body,
				config(symbol, symbol, quoteKey, type));
		assertTrue(quote.isPresent());
		assertEquals(new BigDecimal(current), quote.get().current());
		assertEquals(new BigDecimal(changePct), quote.get().changePct());
	}

	private static MarketProperties.IndexConfig config(String name, String symbol, String quoteKey,
			MarketProperties.MarketType type) {
		MarketProperties.IndexConfig config = new MarketProperties.IndexConfig();
		config.setName(name);
		config.setSymbol(symbol);
		config.setQuoteKey(quoteKey);
		config.setType(type);
		return config;
	}
}
