package space.nebula.nexus.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;
import space.nebula.nexus.common.ApiResponse;
import space.nebula.nexus.common.constant.CacheConstants;
import space.nebula.nexus.config.MarketProperties;
import space.nebula.nexus.payload.response.MarketIndexResponse;
import space.nebula.nexus.payload.response.StockSearchResponse;
import space.nebula.nexus.payload.response.StockTrendResponse;
import space.nebula.nexus.service.impl.MarketDataServiceImpl;
import space.nebula.nexus.service.market.MarketQuoteGateway;
import space.nebula.nexus.utils.RedisUtil;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MarketDataServiceTest {

	@Mock
	private RestClient restClient;
	@Mock
	private RestClient.RequestHeadersUriSpec requestHeadersUriSpec;
	@Mock
	private RestClient.RequestHeadersSpec requestHeadersSpec;
	@Mock
	private RestClient.ResponseSpec responseSpec;

	@Mock
	private RedisUtil redisUtil;

	@Mock
	private MarketProperties marketProperties;

	@Mock
	private Executor asyncExecutor;

	@Mock
	private MarketQuoteGateway marketQuoteGateway;

	private MarketDataServiceImpl marketDataService;

	private String mockQuoteResponse;

	@BeforeEach
	void setUp() throws Exception {
		mockQuoteResponse = tencentRow("us.IXIC", "15000.50", "1.20") + "\n"
				+ tencentRow("s_sh000001", "3050.00", "3.39");

		MarketProperties.IndexConfig ixic = new MarketProperties.IndexConfig();
		ixic.setName("NASDAQ");
		ixic.setSymbol(".ixic");
		ixic.setHqKey("gb_ixic");
		ixic.setQuoteKey("us.IXIC");
		ixic.setType(MarketProperties.MarketType.US);

		MarketProperties.IndexConfig sh = new MarketProperties.IndexConfig();
		sh.setName("SSE Composite");
		sh.setSymbol("sh000001");
		sh.setHqKey("s_sh000001");
		sh.setQuoteKey("s_sh000001");
		sh.setType(MarketProperties.MarketType.CN);

		MarketProperties.ApiUrls urls = new MarketProperties.ApiUrls();
		urls.setHq("http://hq.sinajs.cn/list=");
		urls.setQuote("https://qt.gtimg.cn/q=");
		urls.setKlineCn(
				"https://quotes.sina.cn/cn/api/json_v2.php/CN_MarketData.getKLineData?symbol=%s&scale=%s&ma=no&datalen=%d");
		urls.setKlineUs(
				"http://stock.finance.sina.com.cn/usstock/api/json_v2.php/US_MinKService.getMinK?symbol=%s&type=%s&___qn=3");
		urls.setKlineUsDaily(
				"http://stock.finance.sina.com.cn/usstock/api/json_v2.php/US_MinKService.getDailyK?symbol=%s");

		lenient().when(marketProperties.getIndices()).thenReturn(List.of(ixic, sh));
		lenient().when(marketProperties.getUrls()).thenReturn(urls);
		marketDataService = new MarketDataServiceImpl(restClient, new com.fasterxml.jackson.databind.ObjectMapper(),
				redisUtil, marketProperties, asyncExecutor, marketQuoteGateway);

		// Mock the async executor to run synchronously for tests
		lenient().doAnswer(invocation -> {
			((Runnable) invocation.getArgument(0)).run();
			return null;
		}).when(asyncExecutor).execute(any(Runnable.class));
	}

	@Test
	void getIndices_Success() {
		when(redisUtil.get(anyString(), eq(List.class))).thenReturn(java.util.Optional.empty());
		when(marketQuoteGateway.fetchQuotes(anyList())).thenReturn(mockQuoteResponse);
		mockKlineResponse("[]");

		ApiResponse<List<MarketIndexResponse>> apiResponse = marketDataService.getIndices("1D");

		assertNotNull(apiResponse);
		assertEquals(200, apiResponse.code());
		List<MarketIndexResponse> indices = apiResponse.data();
		assertEquals(2, indices.size());

		MarketIndexResponse nasdaq = indices.stream().filter(i -> i.getSymbol().equals(".ixic")).findFirst()
				.orElse(null);
		assertNotNull(nasdaq);
		assertEquals("NASDAQ", nasdaq.getName());
		assertEquals(new BigDecimal("15000.50"), nasdaq.getCurrent());

		MarketIndexResponse sse = indices.stream().filter(i -> i.getSymbol().equals("sh000001")).findFirst()
				.orElse(null);
		assertNotNull(sse);
		assertEquals("SSE Composite", sse.getName());
		assertEquals(new BigDecimal("3050.00"), sse.getCurrent());
	}

	@Test
	void refreshIndicesReplacesCacheWithFreshData() {
		when(marketQuoteGateway.fetchQuotes(anyList())).thenReturn(mockQuoteResponse);
		mockKlineResponse("[]");

		int refreshedCount = marketDataService.refreshIndices("1D");

		assertEquals(2, refreshedCount);
		verify(redisUtil).set(eq(CacheConstants.buildFullKey(CacheConstants.MARKET_INDICES, CacheConstants.MARKET_1D)),
				anyList(), eq(1L), eq(java.util.concurrent.TimeUnit.MINUTES));
		verify(redisUtil).set(
				eq(CacheConstants.buildFullKey(CacheConstants.MARKET_INDICES_LAST, CacheConstants.MARKET_1D)),
				anyList(), eq(6L), eq(java.util.concurrent.TimeUnit.HOURS));
	}

	@Test
	void getIndexReturnsLastKnownCacheWhenFreshCacheMisses() {
		MarketIndexResponse cached = MarketIndexResponse.builder().name("NASDAQ").symbol(".ixic")
				.current(new BigDecimal("15000.50")).changePct(new BigDecimal("1.20")).sparkline(List.of())
				.isOpen(false).build();
		when(redisUtil.get(eq(CacheConstants.buildFullKey(CacheConstants.MARKET_INDICES, CacheConstants.MARKET_1D)),
				eq(List.class))).thenReturn(java.util.Optional.empty());
		when(redisUtil.get(
				eq(CacheConstants.buildFullKey(CacheConstants.MARKET_INDICES_LAST, CacheConstants.MARKET_1D)),
				eq(List.class))).thenReturn(java.util.Optional.of(List.of(cached)));

		ApiResponse<MarketIndexResponse> response = marketDataService.getIndex(".ixic", "1D");

		assertEquals(200, response.code());
		assertEquals(new BigDecimal("15000.50"), response.data().getCurrent());
		verify(marketQuoteGateway, never()).fetchQuotes(anyList());
	}

	@Test
	void fallbackIndicesReturnsLastKnownCache() {
		MarketIndexResponse cached = MarketIndexResponse.builder().name("SSE Composite").symbol("sh000001")
				.current(new BigDecimal("3050.00")).changePct(new BigDecimal("3.39")).sparkline(List.of()).isOpen(true)
				.build();
		when(redisUtil.get(
				eq(CacheConstants.buildFullKey(CacheConstants.MARKET_INDICES_LAST, CacheConstants.MARKET_1D)),
				eq(List.class))).thenReturn(java.util.Optional.of(List.of(cached)));

		ApiResponse<List<MarketIndexResponse>> response = marketDataService.fallbackIndices("1D",
				new org.springframework.web.client.HttpClientErrorException(
						org.springframework.http.HttpStatus.FORBIDDEN));

		assertEquals(200, response.code());
		assertEquals(1, response.data().size());
		assertEquals("sh000001", response.data().get(0).getSymbol());
	}

	@Test
	void getIndexReturnsUnavailableWhenQuoteProviderRejectsColdCache() {
		when(redisUtil.get(anyString(), eq(List.class))).thenReturn(java.util.Optional.empty());
		when(marketQuoteGateway.fetchQuotes(anyList()))
				.thenThrow(new org.springframework.web.client.HttpClientErrorException(
						org.springframework.http.HttpStatus.FORBIDDEN));

		ApiResponse<MarketIndexResponse> response = marketDataService.getIndex(".ixic", "1D");

		assertEquals(503, response.code());
		assertNull(response.data());
	}

	@Test
	void fallbackIndicesReturnsUnavailableWithoutCache() {
		when(redisUtil.get(anyString(), eq(List.class))).thenReturn(java.util.Optional.empty());

		ApiResponse<List<MarketIndexResponse>> response = marketDataService.fallbackIndices("1D",
				new org.springframework.web.client.HttpClientErrorException(
						org.springframework.http.HttpStatus.FORBIDDEN));

		assertEquals(503, response.code());
		assertNull(response.data());
	}

	@Test
	void searchStocks_Success() throws Exception {
		when(redisUtil.get(anyString(), eq(List.class))).thenReturn(java.util.Optional.empty());

		// Mock RestClient for Suggest API
		when(restClient.get()).thenReturn(requestHeadersUriSpec);
		when(requestHeadersUriSpec.uri(contains("suggest"))).thenReturn(requestHeadersSpec);
		when(requestHeadersSpec.header(anyString(), anyString())).thenReturn(requestHeadersSpec);
		when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);

		String mockSuggest = "var suggestdata_123=\"贵州茅台,11,600519,sh600519,贵州茅台,gzmt,贵州茅台,99,1;Apple,41,AAPL,gb_aapl,Apple Inc.,aapl,Apple,0\";";
		when(responseSpec.body(byte[].class)).thenReturn(mockSuggest.getBytes("GBK"));

		ApiResponse<List<StockSearchResponse>> response = marketDataService.searchStocks("茅台");

		assertNotNull(response);
		assertEquals(200, response.code());
		List<StockSearchResponse> results = response.data();
		assertEquals(2, results.size());

		assertEquals("贵州茅台", results.get(0).getName());
		assertEquals("sh600519", results.get(0).getSymbol());
		assertEquals("CN", results.get(0).getMarket());

		assertEquals("Apple Inc.", results.get(1).getName());
		assertEquals("gb_aapl", results.get(1).getSymbol());
		assertEquals("US", results.get(1).getMarket());
	}

	@Test
	void getStockTrend_Success_Cn() throws Exception {
		when(redisUtil.get(anyString(), eq(StockTrendResponse.class))).thenReturn(java.util.Optional.empty());

		// Mock RestClient for CN HQ and CN K-Line
		when(restClient.get()).thenReturn(requestHeadersUriSpec);
		when(requestHeadersUriSpec.uri(contains("list=sh600519"))).thenReturn(requestHeadersSpec);
		when(requestHeadersSpec.header(anyString(), anyString())).thenReturn(requestHeadersSpec);
		when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);

		String mockHq = "var hq_str_sh600519=\"贵州茅台,1600.00,1590.00,1610.00,1612.00,1588.00,1610.00,1610.10,...\";";
		when(responseSpec.body(byte[].class)).thenReturn(mockHq.getBytes("GBK"));

		// Mock K-line call
		RestClient.RequestHeadersSpec klineHeaderSpec = mock(RestClient.RequestHeadersSpec.class);
		when(requestHeadersUriSpec.uri(contains("getKLineData"))).thenReturn(klineHeaderSpec);
		when(klineHeaderSpec.header(anyString(), anyString())).thenReturn(klineHeaderSpec);
		when(klineHeaderSpec.retrieve()).thenReturn(responseSpec);

		String mockKline = "[{\"day\":\"2026-08-20 15:00:00\",\"open\":\"1580.00\",\"high\":\"1595.00\",\"low\":\"1575.00\",\"close\":\"1590.00\",\"volume\":\"12345\"},"
				+ "{\"day\":\"2026-08-21 15:00:00\",\"open\":\"1590.00\",\"high\":\"1612.00\",\"low\":\"1588.00\",\"close\":\"1610.00\",\"volume\":\"15000\"}]";
		when(responseSpec.body(String.class)).thenReturn(mockKline);

		ApiResponse<StockTrendResponse> response = marketDataService.getStockTrend("sh600519", "1M");

		assertNotNull(response);
		assertEquals(200, response.code());
		StockTrendResponse trend = response.data();
		assertEquals("贵州茅台", trend.getName());
		assertEquals("sh600519", trend.getSymbol());
		assertEquals(new BigDecimal("1610.00"), trend.getCurrent());
		assertEquals(new BigDecimal("1.26"), trend.getChangePct()); // (1610.00 - 1590.00) / 1590.00 * 100 = 1.2578...
																	// -> 1.26
		assertEquals(2, trend.getTrendPoints().size());
		assertEquals("2026-08-20", trend.getTrendPoints().get(0).getDate());
		assertEquals(new BigDecimal("1590.00"), trend.getTrendPoints().get(0).getPrice());
	}

	@Test
	void getStockTrend_MatchesUsTickerLiterally() throws Exception {
		when(redisUtil.get(anyString(), eq(StockTrendResponse.class))).thenReturn(java.util.Optional.empty());

		// Mock RestClient for US HQ and US K-Line
		when(restClient.get()).thenReturn(requestHeadersUriSpec);
		when(requestHeadersUriSpec.uri(contains("list=gb_brk.b"))).thenReturn(requestHeadersSpec);
		when(requestHeadersSpec.header(anyString(), anyString())).thenReturn(requestHeadersSpec);
		when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);

		String mockHq = "var hq_str_gb_brk1b=\"Different symbol,100.00,2.00,2026-08-21 16:00:00,...\";\n"
				+ "var hq_str_gb_brk.b=\"Berkshire Hathaway Class B,175.50,-1.25,2026-08-21 16:00:00,...\";";
		when(responseSpec.body(byte[].class)).thenReturn(mockHq.getBytes("GBK"));

		// Mock K-line call
		RestClient.RequestHeadersSpec klineHeaderSpec = mock(RestClient.RequestHeadersSpec.class);
		when(requestHeadersUriSpec.uri(contains("getDailyK"))).thenReturn(klineHeaderSpec);
		when(klineHeaderSpec.header(anyString(), anyString())).thenReturn(klineHeaderSpec);
		when(klineHeaderSpec.retrieve()).thenReturn(responseSpec);

		String mockKline = "[{\"d\":\"2026-08-20\",\"c\":\"176.00\"},{\"d\":\"2026-08-21\",\"c\":\"175.50\"}]";
		when(responseSpec.body(String.class)).thenReturn(mockKline);

		ApiResponse<StockTrendResponse> response = marketDataService.getStockTrend("BRK.B", "1M");

		assertNotNull(response);
		assertEquals(200, response.code());
		StockTrendResponse trend = response.data();
		assertEquals("Berkshire Hathaway Class B", trend.getName());
		assertEquals("brk.b", trend.getSymbol());
		assertEquals(new BigDecimal("175.50"), trend.getCurrent());
		assertEquals(new BigDecimal("-1.25"), trend.getChangePct());
		assertEquals(2, trend.getTrendPoints().size());
		assertEquals("2026-08-20", trend.getTrendPoints().get(0).getDate());
		assertEquals(new BigDecimal("176.00"), trend.getTrendPoints().get(0).getPrice());
	}

	private void mockKlineResponse(String body) {
		when(restClient.get()).thenReturn(requestHeadersUriSpec);
		when(requestHeadersUriSpec.uri(anyString())).thenReturn(requestHeadersSpec);
		when(requestHeadersSpec.header(anyString(), anyString())).thenReturn(requestHeadersSpec);
		when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);
		when(responseSpec.body(String.class)).thenReturn(body);
	}

	private static String tencentRow(String quoteKey, String current, String changePct) {
		if (quoteKey.startsWith("us.")) {
			String[] fields = new String[33];
			java.util.Arrays.fill(fields, "0");
			fields[3] = current;
			fields[32] = changePct;
			return "v_" + quoteKey + "=\"" + String.join("~", fields) + "\";";
		}
		return "v_" + quoteKey + "=\"1~name~000001~" + current + "~0~" + changePct + "\";";
	}
}
