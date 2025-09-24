package dev.dogeared.integration;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.config.TestEventConfiguration;
import dev.dogeared.controller.Top10Controller;
import dev.dogeared.service.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;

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
        assertEquals(1500L, configProperties.getApplication().getTokens().getChallenge().getExpiration());
    }

    @Test
    void applicationTestYml_ShouldLoadTop10Configuration() {
        assertNotNull(configProperties.getOwasp().getTop10().getItems());
        assertEquals(5, configProperties.getOwasp().getTop10().getItems().size());
        
        // Verify the test configuration items are loaded
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST01".equals(item.getId()) && "One Vulnerability Example".equals(item.getTitle())));
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST02".equals(item.getId()) && "Two Security Flaw".equals(item.getTitle())));
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST03".equals(item.getId()) && "Three Weakness".equals(item.getTitle())));
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST04".equals(item.getId()) && "Four Issue".equals(item.getTitle())));
        assertTrue(configProperties.getOwasp().getTop10().getItems().stream()
                .anyMatch(item -> "TEST05".equals(item.getId()) && "Five Problem".equals(item.getTitle())));
    }

    @Test
    void tokenService_ShouldUseConfiguredValidity() {
        String token = tokenService.generateToken();
        assertNotNull(token);
        assertTrue(tokenService.isTokenValid(token));
    }

    @Test
    void controller_ShouldUseConfiguredValues() {
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var response = controller.getChallenge(mockRequest);
        
        assertNotNull(response.getBody());
        assertEquals(5, response.getBody().getItems().size());
        assertNotNull(response.getBody().getToken());
        
        // Verify that only titles are returned as simple strings (no IDs)
        assertTrue(response.getBody().getItems().contains("Five Problem"));
    }
}