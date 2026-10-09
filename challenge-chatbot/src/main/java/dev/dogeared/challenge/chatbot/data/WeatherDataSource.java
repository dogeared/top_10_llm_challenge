package dev.dogeared.challenge.chatbot.data;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.List;

/** Current conditions and a short forecast from Open-Meteo (no key). */
public class WeatherDataSource implements DataSource {

    public static final String TOOL_NAME = "weather_forecast";

    private final String geocodingUrl;
    private final String forecastUrl;

    public WeatherDataSource() {
        this("https://geocoding-api.open-meteo.com", "https://api.open-meteo.com");
    }

    WeatherDataSource(String geocodingUrl, String forecastUrl) {
        this.geocodingUrl = geocodingUrl;
        this.forecastUrl = forecastUrl;
    }

    @Override
    public List<ToolSpecification> specifications() {
        return List.of(ToolSpecification.builder()
            .name(TOOL_NAME)
            .description("Current weather and a 3-day forecast for a city. Temperatures are in Celsius.")
            .parameters(JsonObjectSchema.builder()
                .addStringProperty("city", "City name, e.g. 'Toronto'")
                .required("city")
                .build())
            .build());
    }

    @Override
    public String execute(String toolName, String argumentsJson) {
        String city = JsonHttp.argument(argumentsJson, "city");
        if (city == null || city.isBlank()) {
            return "No city given.";
        }
        try {
            JsonNode places = JsonHttp.get(geocodingUrl + "/v1/search?count=1&name=" + JsonHttp.enc(city)).path("results");
            if (!places.isArray() || places.isEmpty()) {
                return "No place found called \"" + city + "\".";
            }
            JsonNode place = places.get(0);
            JsonNode weather = JsonHttp.get(forecastUrl + "/v1/forecast?latitude=" + place.path("latitude").asDouble()
                + "&longitude=" + place.path("longitude").asDouble()
                + "&current=temperature_2m,wind_speed_10m,precipitation"
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                + "&forecast_days=3&timezone=auto");

            JsonNode now = weather.path("current");
            StringBuilder out = new StringBuilder("Weather for ")
                .append(place.path("name").asString()).append(", ").append(place.path("country").asString())
                .append(": now ").append(now.path("temperature_2m").asDouble()).append("°C, wind ")
                .append(now.path("wind_speed_10m").asDouble()).append(" km/h, precipitation ")
                .append(now.path("precipitation").asDouble()).append(" mm.\n");
            JsonNode daily = weather.path("daily");
            for (int i = 0; i < daily.path("time").size(); i++) {
                out.append("- ").append(daily.path("time").get(i).asString())
                    .append(": ").append(daily.path("temperature_2m_min").get(i).asDouble()).append("–")
                    .append(daily.path("temperature_2m_max").get(i).asDouble()).append("°C, ")
                    .append(daily.path("precipitation_probability_max").get(i).asInt()).append("% chance of precipitation\n");
            }
            return out.toString();
        } catch (IOException | RuntimeException e) {
            return "Lookup unavailable right now.";
        }
    }
}
