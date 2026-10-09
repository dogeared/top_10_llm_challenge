package dev.dogeared.challenge.chatbot.data;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

/** MLB schedules and results from the public MLB Stats API (no key). */
public class MlbDataSource implements DataSource {

    public static final String SCHEDULE_TOOL = "mlb_schedule";
    public static final String WORLD_SERIES_TOOL = "mlb_world_series_winner";
    private static final int MAX_GAMES = 12;
    private static final int MAX_DAYS = 30;

    private final String baseUrl;

    public MlbDataSource() {
        this("https://statsapi.mlb.com");
    }

    MlbDataSource(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    @Override
    public List<ToolSpecification> specifications() {
        return List.of(
            ToolSpecification.builder()
                .name(SCHEDULE_TOOL)
                .description("List Major League Baseball games for one team: upcoming games, or "
                    + "recent results when days_back is used. Dates are UTC.")
                .parameters(JsonObjectSchema.builder()
                    .addStringProperty("team", "Team name or nickname, e.g. 'Toronto Blue Jays' or 'Yankees'")
                    .addIntegerProperty("days_ahead", "How many days ahead to list (default 14, max 30)")
                    .addIntegerProperty("days_back", "How many past days to include (default 0, max 30)")
                    .required("team")
                    .build())
                .build(),
            ToolSpecification.builder()
                .name(WORLD_SERIES_TOOL)
                .description("Who won the World Series (and the final game score) in a given season.")
                .parameters(JsonObjectSchema.builder()
                    .addIntegerProperty("season", "Season year, e.g. 2025. Defaults to last year.")
                    .build())
                .build());
    }

    @Override
    public String execute(String toolName, String argumentsJson) {
        try {
            return switch (toolName) {
                case SCHEDULE_TOOL -> schedule(argumentsJson);
                case WORLD_SERIES_TOOL -> worldSeries(argumentsJson);
                default -> "Unknown lookup: " + toolName;
            };
        } catch (IOException | RuntimeException e) {
            return "Lookup unavailable right now.";
        }
    }

    private String schedule(String args) throws IOException {
        String team = JsonHttp.argument(args, "team");
        if (team == null || team.isBlank()) {
            return "No team given.";
        }
        JsonNode match = findTeam(team);
        if (match == null) {
            return "No MLB team matches \"" + team + "\".";
        }
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        int ahead = clamp(intArgument(args, "days_ahead", 14), 1, MAX_DAYS);
        int back = clamp(intArgument(args, "days_back", 0), 0, MAX_DAYS);
        JsonNode schedule = JsonHttp.get(baseUrl + "/api/v1/schedule?sportId=1&teamId=" + match.path("id").asInt()
            + "&startDate=" + today.minusDays(back) + "&endDate=" + today.plusDays(ahead));

        StringBuilder out = new StringBuilder(match.path("name").asString()).append(" games:\n");
        int count = 0;
        for (JsonNode day : schedule.path("dates")) {
            for (JsonNode game : day.path("games")) {
                if (count++ >= MAX_GAMES) {
                    return out.toString();
                }
                out.append("- ").append(game.path("gameDate").asString())
                    .append(": ").append(game.path("teams").path("away").path("team").path("name").asString())
                    .append(" at ").append(game.path("teams").path("home").path("team").path("name").asString())
                    .append(" (").append(game.path("venue").path("name").asString()).append(") - ")
                    .append(game.path("status").path("detailedState").asString());
                JsonNode away = game.path("teams").path("away").path("score");
                if (!away.isMissingNode()) {
                    out.append(", score ").append(away.asInt()).append("-")
                        .append(game.path("teams").path("home").path("score").asInt());
                }
                out.append('\n');
            }
        }
        return count == 0 ? out.append("No games in that range (off-season?).").toString() : out.toString();
    }

    private String worldSeries(String args) throws IOException {
        int season = intArgument(args, "season", LocalDate.now(ZoneOffset.UTC).getYear() - 1);
        JsonNode schedule = JsonHttp.get(baseUrl + "/api/v1/schedule?sportId=1&gameType=W&season=" + season);
        JsonNode last = null;
        for (JsonNode day : schedule.path("dates")) {
            for (JsonNode game : day.path("games")) {
                last = game;
            }
        }
        if (last == null) {
            return "No World Series games found for " + season + ".";
        }
        JsonNode home = last.path("teams").path("home");
        JsonNode away = last.path("teams").path("away");
        JsonNode winner = home.path("isWinner").asBoolean() ? home : away;
        return "The " + winner.path("team").path("name").asString() + " won the " + season
            + " World Series. Final game: " + away.path("team").path("name").asString() + " "
            + away.path("score").asInt() + ", " + home.path("team").path("name").asString() + " "
            + home.path("score").asInt() + ".";
    }

    private JsonNode findTeam(String query) throws IOException {
        String needle = query.toLowerCase(Locale.ROOT).trim();
        for (JsonNode team : JsonHttp.get(baseUrl + "/api/v1/teams?sportId=1").path("teams")) {
            String name = team.path("name").asString("").toLowerCase(Locale.ROOT);
            String nickname = team.path("teamName").asString("").toLowerCase(Locale.ROOT);
            if (name.equals(needle) || nickname.equals(needle) || name.contains(needle)) {
                return team;
            }
        }
        return null;
    }

    private static int intArgument(String args, String field, int fallback) {
        String raw = JsonHttp.argument(args, field);
        try {
            return raw == null ? fallback : Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
