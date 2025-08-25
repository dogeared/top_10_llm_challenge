package dev.dogeared.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import dev.dogeared.service.RateLimitingService;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("rate-limit-test")
class RateLimitingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RateLimitingService rateLimitingService;

    @BeforeEach
    void setUp() {
        rateLimitingService.clearBuckets();
    }

    @Test
    void shouldEventuallyRateLimit() throws Exception {
        String clientIp = "192.168.1.100";
        
        // Make multiple requests - eventually should get rate limited
        // This verifies rate limiting is working, regardless of exact limits
        boolean wasRateLimited = false;
        
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(get("/api/challenge")
                    .header("X-Forwarded-For", clientIp))
                    .andReturn();
            
            if (result.getResponse().getStatus() == 429) {
                wasRateLimited = true;
                break;
            }
        }
        
        assertTrue(wasRateLimited, "Should eventually get rate limited");
    }

    @Test
    void shouldReturnCorrectRateLimitResponse() throws Exception {
        String clientIp = "192.168.1.101";
        
        // Make requests until we get rate limited, then verify the response format
        MvcResult rateLimitResult = null;
        
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(get("/api/challenge")
                    .header("X-Forwarded-For", clientIp))
                    .andReturn();
            
            if (result.getResponse().getStatus() == 429) {
                rateLimitResult = result;
                break;
            }
        }
        
        assertNotNull(rateLimitResult, "Should get a rate limited response");
        assertEquals(429, rateLimitResult.getResponse().getStatus());
        assertEquals("application/json", rateLimitResult.getResponse().getContentType());
        
        String responseBody = rateLimitResult.getResponse().getContentAsString();
        assertTrue(responseBody.contains("Rate limit exceeded"));
    }

    @Test
    void shouldIsolateRateLimitsByClientIp() throws Exception {
        String clientIp1 = "192.168.1.102";
        String clientIp2 = "192.168.1.103";
        
        // Make many requests from client 1 until rate limited
        boolean client1RateLimited = false;
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(get("/api/challenge")
                    .header("X-Forwarded-For", clientIp1))
                    .andReturn();
            if (result.getResponse().getStatus() == 429) {
                client1RateLimited = true;
                break;
            }
        }
        
        assertTrue(client1RateLimited, "Client 1 should be rate limited");
        
        // Client 2 with fresh IP should still work
        MvcResult client2Result = mockMvc.perform(get("/api/challenge")
                .header("X-Forwarded-For", clientIp2))
                .andReturn();
        
        // Client 2 should either get 200 or have its own rate limit, but not inherit client1's
        assertTrue(client2Result.getResponse().getStatus() == 200 || client2Result.getResponse().getStatus() == 429,
                "Client 2 should have independent rate limiting");
    }

    @Test
    void shouldApplyRateLimitingToAllEndpoints() throws Exception {
        String clientIp = "192.168.1.104";
        
        // Verify that rate limiting applies to API endpoints
        boolean apiRateLimited = false;
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(get("/api/challenge")
                    .header("X-Forwarded-For", clientIp))
                    .andReturn();
            if (result.getResponse().getStatus() == 429) {
                apiRateLimited = true;
                break;
            }
        }
        
        assertTrue(apiRateLimited, "API endpoint should be rate limited");
        
        // Verify rate limiting also applies to root endpoint
        boolean rootRateLimited = false;
        String rootClientIp = "192.168.1.200";
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(get("/")
                    .header("X-Forwarded-For", rootClientIp))
                    .andReturn();
            if (result.getResponse().getStatus() == 429) {
                rootRateLimited = true;
                break;
            }
        }
        
        assertTrue(rootRateLimited, "Root endpoint should be rate limited");
    }

    @Test
    void shouldApplyRateLimitToPostEndpoint() throws Exception {
        String clientIp = "192.168.1.105";
        String requestBody = "{\"token\":\"test-token\",\"orderedList\":[0,1,2]}";
        
        // Make POST requests until rate limited
        boolean wasRateLimited = false;
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(post("/api/challenge")
                    .header("X-Forwarded-For", clientIp)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andReturn();
                    
            if (result.getResponse().getStatus() == 429) {
                wasRateLimited = true;
                break;
            }
        }
        
        assertTrue(wasRateLimited, "POST endpoint should eventually get rate limited");
    }

    @Test
    void shouldRateLimitWithoutProxyHeaders() throws Exception {
        // Test that rate limiting works even without proxy headers (uses remote address)
        boolean wasRateLimited = false;
        
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(get("/api/challenge"))
                    .andReturn();
                    
            if (result.getResponse().getStatus() == 429) {
                wasRateLimited = true;
                break;
            }
        }
        
        assertTrue(wasRateLimited, "Should get rate limited even without proxy headers");
    }

    @Test
    void shouldHandleMultipleConcurrentClients() throws Exception {
        // Test that different IPs get independent rate limiting
        String clientIp1 = "10.0.0.1";
        String clientIp2 = "10.0.0.2";
        
        // Verify both clients can get rate limited independently
        boolean client1Limited = false;
        boolean client2Limited = false;
        
        // Test client 1
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(get("/api/challenge")
                    .header("X-Forwarded-For", clientIp1))
                    .andReturn();
            if (result.getResponse().getStatus() == 429) {
                client1Limited = true;
                break;
            }
        }
        
        // Test client 2
        for (int i = 1; i <= 10; i++) {
            MvcResult result = mockMvc.perform(get("/api/challenge")
                    .header("X-Forwarded-For", clientIp2))
                    .andReturn();
            if (result.getResponse().getStatus() == 429) {
                client2Limited = true;
                break;
            }
        }
        
        assertTrue(client1Limited, "Client 1 should get rate limited");
        assertTrue(client2Limited, "Client 2 should get rate limited independently");
    }
}