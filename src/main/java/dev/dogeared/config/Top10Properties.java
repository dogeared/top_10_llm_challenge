package dev.dogeared.config;

import dev.dogeared.model.Top10Item;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties(prefix = "owasp.top10")
public class Top10Properties {
    private List<Top10Item> items;

    public List<Top10Item> getItems() {
        return items;
    }

    public void setItems(List<Top10Item> items) {
        this.items = items;
    }
}