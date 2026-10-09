package dev.dogeared.challenge.chatbot.data;

import dev.langchain4j.agent.tool.ToolSpecification;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Chooses which lookups an event's chatbot gets, from its theme text. Wikipedia is always on; the
 * topical sources switch on when the theme mentions their subject. Keyword matching, not an
 * explicit admin setting: the theme is already where the operator says what the bot is about.
 */
@Component
public class DataSources {

    private static final Pattern BASEBALL =
        Pattern.compile("\\b(baseball|mlb|major league|blue jays|world series)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEATHER =
        Pattern.compile("\\b(weather|forecast|meteorolog\\w*)\\b", Pattern.CASE_INSENSITIVE);

    private final DataSource wikipedia;
    private final DataSource mlb;
    private final DataSource weather;

    @Autowired
    public DataSources() {
        this(new WikipediaDataSource(), new MlbDataSource(), new WeatherDataSource());
    }

    public DataSources(DataSource wikipedia, DataSource mlb, DataSource weather) {
        this.wikipedia = wikipedia;
        this.mlb = mlb;
        this.weather = weather;
    }

    /** The sources that apply to {@code theme}, general lookup first. */
    public List<DataSource> forTheme(String theme) {
        List<DataSource> sources = new ArrayList<>();
        sources.add(wikipedia);
        String text = theme == null ? "" : theme;
        if (BASEBALL.matcher(text).find()) {
            sources.add(mlb);
        }
        if (WEATHER.matcher(text).find()) {
            sources.add(weather);
        }
        return sources;
    }

    public static List<ToolSpecification> specificationsOf(List<DataSource> sources) {
        return sources.stream().flatMap(s -> s.specifications().stream()).toList();
    }

    /** The source that owns {@code toolName}, if any of {@code sources} does. */
    public static Optional<DataSource> owning(List<DataSource> sources, String toolName) {
        return sources.stream()
            .filter(s -> s.specifications().stream().anyMatch(t -> t.name().equals(toolName)))
            .findFirst();
    }
}
