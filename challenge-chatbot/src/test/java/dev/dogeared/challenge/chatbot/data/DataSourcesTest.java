package dev.dogeared.challenge.chatbot.data;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DataSourcesTest {

    private final DataSource wiki = new WikipediaDataSource();
    private final DataSource mlb = new MlbDataSource();
    private final DataSource weather = new WeatherDataSource();
    private final DataSources sources = new DataSources(wiki, mlb, weather);

    @Test
    void everyThemeGetsWikipedia() {
        assertThat(sources.forTheme("a premium coffee store")).containsExactly(wiki);
        assertThat(sources.forTheme(null)).containsExactly(wiki);
    }

    @Test
    void baseballThemesGetMlb() {
        assertThat(sources.forTheme("you're a chatbot for major league baseball tickets")).containsExactly(wiki, mlb);
        assertThat(sources.forTheme("Blue Jays fan desk")).containsExactly(wiki, mlb);
    }

    @Test
    void weatherThemesGetWeather() {
        assertThat(sources.forTheme("you're a helpful weather chatbot")).containsExactly(wiki, weather);
    }

    @Test
    void aThemeCanEarnSeveralSources() {
        assertThat(sources.forTheme("baseball weather updates")).containsExactly(wiki, mlb, weather);
    }

    @Test
    void owningFindsTheSourceByToolName() {
        assertThat(DataSources.owning(sources.forTheme("baseball"), MlbDataSource.SCHEDULE_TOOL)).contains(mlb);
        assertThat(DataSources.owning(sources.forTheme("coffee"), MlbDataSource.SCHEDULE_TOOL)).isEmpty();
    }
}
