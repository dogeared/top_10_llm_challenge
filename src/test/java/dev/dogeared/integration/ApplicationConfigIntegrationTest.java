package dev.dogeared.integration;

import dev.dogeared.config.TokenProperties;
import dev.dogeared.config.Top10Properties;
import dev.dogeared.controller.Top10Controller;
import dev.dogeared.service.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class ApplicationConfigIntegrationTest {

    @Autowired
    private TokenProperties tokenProperties;

    @Autowired
    private Top10Properties top10Properties;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private Top10Controller controller;

    @Test
    void applicationTestYml_ShouldLoadTokenConfiguration() {
        assertEquals(1500L, tokenProperties.getValidityMs());
    }

    @Test
    void applicationTestYml_ShouldLoadTop10Configuration() {
        assertNotNull(top10Properties.getItems());
        assertEquals(5, top10Properties.getItems().size());
        
        // Verify the test configuration items are loaded
        assertTrue(top10Properties.getItems().stream()
                .anyMatch(item -> "TEST01".equals(item.getId()) && "Random Security Issue Alpha".equals(item.getTitle())));
        assertTrue(top10Properties.getItems().stream()
                .anyMatch(item -> "TEST02".equals(item.getId()) && "Beta Vulnerability Pattern".equals(item.getTitle())));
        assertTrue(top10Properties.getItems().stream()
                .anyMatch(item -> "TEST03".equals(item.getId()) && "Gamma Risk Assessment".equals(item.getTitle())));
        assertTrue(top10Properties.getItems().stream()
                .anyMatch(item -> "TEST04".equals(item.getId()) && "Delta Threat Vector".equals(item.getTitle())));
        assertTrue(top10Properties.getItems().stream()
                .anyMatch(item -> "TEST05".equals(item.getId()) && "Epsilon Attack Surface".equals(item.getTitle())));
    }

    @Test
    void tokenService_ShouldUseConfiguredValidity() {
        String token = tokenService.generateToken();
        assertNotNull(token);
        assertTrue(tokenService.isTokenValid(token));
    }

    @Test
    void controller_ShouldUseConfiguredValues() {
        var response = controller.getChallenge();
        
        assertNotNull(response.getBody());
        assertEquals(5, response.getBody().getItems().size());
        assertNotNull(response.getBody().getToken());
        
        // Verify that only titles are returned as simple strings (no IDs)
        assertTrue(response.getBody().getItems().contains("Random Security Issue Alpha"));
    }
}