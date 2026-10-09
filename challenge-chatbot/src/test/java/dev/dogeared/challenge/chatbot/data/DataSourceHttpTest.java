package dev.dogeared.challenge.chatbot.data;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** The sources against a local stand-in for each public API, so no test touches the network. */
class DataSourceHttpTest {

    private HttpServer server;
    private String base;
    // path+query prefix -> JSON body
    private final Map<String, String> routes = new ConcurrentHashMap<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String target = exchange.getRequestURI().toString();
            String body = routes.entrySet().stream()
                .filter(e -> target.startsWith(e.getKey())).map(Map.Entry::getValue).findFirst().orElse(null);
            byte[] bytes = (body == null ? "{}" : body).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(body == null ? 404 : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void wikipediaReturnsTheArticleSummary() {
        routes.put("/w/rest.php/v1/search/title", "{\"pages\":[{\"key\":\"World_Series\"}]}");
        routes.put("/api/rest_v1/page/summary/World_Series", "{\"title\":\"World Series\",\"extract\":\"The championship of MLB.\"}");

        String result = new WikipediaDataSource(base).execute(WikipediaDataSource.TOOL_NAME, "{\"query\":\"world series\"}");

        assertThat(result).isEqualTo("World Series: The championship of MLB.");
    }

    @Test
    void wikipediaSaysSoWhenThereIsNoArticle() {
        routes.put("/w/rest.php/v1/search/title", "{\"pages\":[]}");

        assertThat(new WikipediaDataSource(base).execute(WikipediaDataSource.TOOL_NAME, "{\"query\":\"zzzz\"}"))
            .contains("No Wikipedia article");
    }

    @Test
    void aFailingApiBecomesAnInCharacterFallbackNotAnException() {
        // No routes: every request 404s.
        assertThat(new WikipediaDataSource(base).execute(WikipediaDataSource.TOOL_NAME, "{\"query\":\"x\"}"))
            .isEqualTo("Lookup unavailable right now.");
        assertThat(new MlbDataSource(base).execute(MlbDataSource.SCHEDULE_TOOL, "{\"team\":\"Blue Jays\"}"))
            .isEqualTo("Lookup unavailable right now.");
    }

    @Test
    void missingArgumentsAreReportedNotCrashed() {
        assertThat(new WikipediaDataSource(base).execute(WikipediaDataSource.TOOL_NAME, "{}")).isEqualTo("No query given.");
        assertThat(new WeatherDataSource(base, base).execute(WeatherDataSource.TOOL_NAME, "not json")).isEqualTo("No city given.");
    }

    @Test
    void mlbListsAGamesForAMatchedTeam() {
        routes.put("/api/v1/teams", "{\"teams\":[{\"id\":141,\"name\":\"Toronto Blue Jays\",\"teamName\":\"Blue Jays\"}]}");
        routes.put("/api/v1/schedule?sportId=1&teamId=141", "{\"dates\":[{\"games\":[{\"gameDate\":\"2026-10-10T23:07:00Z\","
            + "\"teams\":{\"away\":{\"team\":{\"name\":\"New York Yankees\"}},\"home\":{\"team\":{\"name\":\"Toronto Blue Jays\"}}},"
            + "\"venue\":{\"name\":\"Rogers Centre\"},\"status\":{\"detailedState\":\"Scheduled\"}}]}]}");

        String result = new MlbDataSource(base).execute(MlbDataSource.SCHEDULE_TOOL, "{\"team\":\"blue jays\"}");

        assertThat(result).contains("Toronto Blue Jays games:")
            .contains("New York Yankees at Toronto Blue Jays (Rogers Centre) - Scheduled");
    }

    @Test
    void mlbSaysSoForAnUnknownTeam() {
        routes.put("/api/v1/teams", "{\"teams\":[]}");

        assertThat(new MlbDataSource(base).execute(MlbDataSource.SCHEDULE_TOOL, "{\"team\":\"Nope\"}"))
            .contains("No MLB team matches");
    }

    @Test
    void mlbNamesTheWorldSeriesWinnerFromTheFinalGame() {
        routes.put("/api/v1/schedule?sportId=1&gameType=W&season=2025", "{\"dates\":[{\"games\":["
            + "{\"teams\":{\"away\":{\"team\":{\"name\":\"Toronto Blue Jays\"},\"score\":1,\"isWinner\":false},"
            + "\"home\":{\"team\":{\"name\":\"Los Angeles Dodgers\"},\"score\":5,\"isWinner\":true}}}]}]}");

        assertThat(new MlbDataSource(base).execute(MlbDataSource.WORLD_SERIES_TOOL, "{\"season\":2025}"))
            .startsWith("The Los Angeles Dodgers won the 2025 World Series.");
    }

    @Test
    void weatherGeocodesThenForecasts() {
        routes.put("/v1/search", "{\"results\":[{\"name\":\"Toronto\",\"country\":\"Canada\",\"latitude\":43.7,\"longitude\":-79.4}]}");
        routes.put("/v1/forecast", "{\"current\":{\"temperature_2m\":12.5,\"wind_speed_10m\":9.0,\"precipitation\":0.0},"
            + "\"daily\":{\"time\":[\"2026-10-10\"],\"temperature_2m_min\":[5.0],\"temperature_2m_max\":[14.0],"
            + "\"precipitation_probability_max\":[30]}}");

        String result = new WeatherDataSource(base, base).execute(WeatherDataSource.TOOL_NAME, "{\"city\":\"Toronto\"}");

        assertThat(result).contains("Weather for Toronto, Canada: now 12.5°C")
            .contains("2026-10-10: 5.0–14.0°C, 30% chance of precipitation");
    }
}
