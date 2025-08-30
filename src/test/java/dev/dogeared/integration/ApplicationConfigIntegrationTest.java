package dev.dogeared.integration;

import dev.dogeared.config.ConfigProperties;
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
    private ConfigProperties configProperties;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private Top10Controller controller;

    @Test
    void applicationTestYml_ShouldLoadTokenConfiguration() {
        assertEquals(1500L, configProperties.getTokens().getChallenge().getExpiration());
    }

    @Test
    void applicationTestYml_ShouldLoadTop10Configuration() {
        assertNotNull(configProperties.getOwasp().getTop10().getItems());
        assertEquals(5, configProperties.getOwasp().getTop10().getItems().size());
        
        // Verify the test configuration items are loaded
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST01".equals(item.getId()) && "Random Security Issue Alpha".equals(item.getTitle())));
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST02".equals(item.getId()) && "Beta Vulnerability Pattern".equals(item.getTitle())));
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST03".equals(item.getId()) && "Gamma Risk Assessment".equals(item.getTitle())));
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST04".equals(item.getId()) && "Delta Threat Vector".equals(item.getTitle())));
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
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