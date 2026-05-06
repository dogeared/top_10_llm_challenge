package dev.dogeared.integration;

import dev.dogeared.config.ConfigProperties;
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

    @Test
    void applicationTestYml_ShouldLoadTokenConfiguration() {
        assertEquals(1500L, configProperties.getApplication().getTokens().getChallenge().getExpiration());
    }

    @Test
    void applicationTestYml_ShouldLoadTop10Configuration() {
        assertNotNull(configProperties.getOwasp().getTop10().getItems());
        assertEquals(5, configProperties.getOwasp().getTop10().getItems().size());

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
}
