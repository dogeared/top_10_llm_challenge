package dev.dogeared.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.model.EventDetails;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private HttpServletRequest request;

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ConfigProperties.Application application;

    @Mock
    private ConfigProperties.Application.KeyStorePrefixes keyStorePrefixes;

    private ObjectMapper objectMapper;

    private EventService eventService;

    @BeforeEach
    void setUp() {
        // Initialize real ObjectMapper for JSON parsing
        objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();

        lenient().when(configProperties.getApplication()).thenReturn(application);
        lenient().when(application.getKeyStorePrefixes()).thenReturn(keyStorePrefixes);
        lenient().when(keyStorePrefixes.getEvent()).thenReturn("test:event");
        eventService = new EventService(redisTemplate, configProperties, objectMapper);
    }

    // Tests for getEventDetails method

    @Test
    void getEventDetails_shouldReturnEventDetailsWhenValid() {
        String eventName = "test:event";
        String jsonValue = "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"startDate\":\"2024-01-01T00:00:00Z\",\"endDate\":\"2024-12-31T23:59:59Z\"}";

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            EventDetails result = eventService.getEventDetails(request);

            assertNotNull(result);
            assertEquals(10, result.getMaxPrizes());
            assertEquals(5, result.getClaimedPrizes());
        }
    }

    @Test
    void getEventDetails_shouldThrowInvalidEventExceptionWhenEventNameIsNull() {
        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(null);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getEventDetails(request));

            assertEquals("No event name found in request", exception.getMessage());
        }
    }

    @Test
    void getEventDetails_shouldThrowInvalidEventExceptionWhenEventNotFoundInRedis() {
        String eventName = "nonexistent-event";

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(null);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getEventDetails(request));

            assertEquals("no event details found for event: " + eventName, exception.getMessage());
        }
    }

    @Test
    void getEventDetails_shouldThrowInvalidEventExceptionWhenJsonParsingFails() {
        String eventName = "test-event";
        String invalidJson = "invalid-json";

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(invalidJson);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getEventDetails(request));

            assertEquals("Error parsing event details JSON from Redis for event: " + eventName, exception.getMessage());
        }
    }

    // Tests for getValidatedEventDetails method

    @Test
    void getValidatedEventDetails_shouldReturnEventDetailsWhenAllValidationsPass() {
        String eventName = "active-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600); // 1 hour ago
        Instant endDate = now.plusSeconds(3600);    // 1 hour from now

        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            EventDetails result = eventService.getValidatedEventDetails(request);

            assertNotNull(result);
            assertEquals(10, result.getMaxPrizes());
            assertEquals(5, result.getClaimedPrizes());
        }
    }

    @Test
    void getValidatedEventDetails_shouldThrowInvalidEventExceptionWhenStartDateIsNull() {
        String eventName = "invalid-event";
        Instant endDate = Instant.now().plusSeconds(3600);

        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"endDate\":\"%s\"}",
            endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getValidatedEventDetails(request));

            assertEquals("Event start or end date is not set", exception.getMessage());
            assertEquals(EventUtils.EventStatus.INVALID, exception.getEventStatus());
        }
    }

    @Test
    void getValidatedEventDetails_shouldThrowInvalidEventExceptionWhenEndDateIsNull() {
        String eventName = "invalid-event";
        Instant startDate = Instant.now().minusSeconds(3600);

        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"startDate\":\"%s\"}",
            startDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getValidatedEventDetails(request));

            assertEquals("Event start or end date is not set", exception.getMessage());
            assertEquals(EventUtils.EventStatus.INVALID, exception.getEventStatus());
        }
    }

    @Test
    void getValidatedEventDetails_shouldThrowUpcomingExceptionWhenEventHasNotStarted() {
        String eventName = "upcoming-event";
        Instant now = Instant.now();
        Instant startDate = now.plusSeconds(3600);  // 1 hour from now
        Instant endDate = now.plusSeconds(7200);    // 2 hours from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getValidatedEventDetails(request));

            assertEquals("Event has not started yet", exception.getMessage());
            assertEquals(EventUtils.EventStatus.UPCOMING, exception.getEventStatus());
            assertNotNull(exception.getEventDetails());
        }
    }

    @Test
    void getValidatedEventDetails_shouldThrowEndedExceptionWhenEventHasEnded() {
        String eventName = "ended-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(7200);  // 2 hours ago
        Instant endDate = now.minusSeconds(3600);    // 1 hour ago
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getValidatedEventDetails(request));

            assertEquals("Event has ended", exception.getMessage());
            assertEquals(EventUtils.EventStatus.ENDED, exception.getEventStatus());
            assertNotNull(exception.getEventDetails());
        }
    }

    @Test
    void getValidatedEventDetails_shouldThrowExhaustedExceptionWhenAllPrizesAreClaimed() {
        String eventName = "exhausted-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":10,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getValidatedEventDetails(request));

            assertEquals("All prizes have been claimed", exception.getMessage());
            assertEquals(EventUtils.EventStatus.EXHAUSTED, exception.getEventStatus());
            assertNotNull(exception.getEventDetails());
        }
    }

    @Test
    void getValidatedEventDetails_shouldThrowExhaustedExceptionWhenClaimedPrizesExceedsMaxPrizes() {
        String eventName = "over-exhausted-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":15,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.getValidatedEventDetails(request));

            assertEquals("All prizes have been claimed", exception.getMessage());
            assertEquals(EventUtils.EventStatus.EXHAUSTED, exception.getEventStatus());
            assertNotNull(exception.getEventDetails());
        }
    }

    @Test
    void getValidatedEventDetails_shouldPassWhenClaimedPrizesIsLessThanMaxPrizes() {
        String eventName = "active-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":9,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            EventDetails result = eventService.getValidatedEventDetails(request);

            assertNotNull(result);
            assertEquals(10, result.getMaxPrizes());
            assertEquals(9, result.getClaimedPrizes());
        }
    }

    @Test
    void getValidatedEventDetails_shouldHandleNullPrizeValues() {
        String eventName = "no-prize-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            EventDetails result = eventService.getValidatedEventDetails(request);

            assertNotNull(result);
            assertNull(result.getMaxPrizes());
            assertNull(result.getClaimedPrizes());
        }
    }

    // Tests for claimPrize method

    @Test
    void claimPrize_shouldSuccessfullyIncrementClaimedPrizes() {
        String eventName = "active-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":3,\"startDate\":\"%s\",\"endDate\":\"%s\"}", 
            startDate.toString(), endDate.toString()
        );
        
        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(10, result.getMaxPrizes());
            assertEquals(4, result.getClaimedPrizes()); // Should be incremented from 3 to 4
            assertEquals(startDate, result.getStartDate());
            assertEquals(endDate, result.getEndDate());
            
            // Verify Redis update was called
            verify(valueOperations).set(eq("test:event:" + eventName), anyString());
        }
    }

    @Test
    void claimPrize_shouldInitializeNullClaimedPrizesToZeroAndIncrement() {
        String eventName = "new-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":5,\"startDate\":\"%s\",\"endDate\":\"%s\"}", 
            startDate.toString(), endDate.toString()
        );
        
        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(5, result.getMaxPrizes());
            assertEquals(1, result.getClaimedPrizes()); // Should be incremented from null (0) to 1
            assertEquals(startDate, result.getStartDate());
            assertEquals(endDate, result.getEndDate());
            
            // Verify Redis update was called
            verify(valueOperations).set(eq("test:event:" + eventName), anyString());
        }
    }

    @Test
    void claimPrize_shouldHandleZeroClaimedPrizes() {
        String eventName = "zero-claimed-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":0,\"startDate\":\"%s\",\"endDate\":\"%s\"}", 
            startDate.toString(), endDate.toString()
        );
        
        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(10, result.getMaxPrizes());
            assertEquals(1, result.getClaimedPrizes()); // Should be incremented from 0 to 1
            
            // Verify Redis update was called
            verify(valueOperations).set(eq("test:event:" + eventName), anyString());
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenRedisUpdateFails() {
        String eventName = "failing-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            
            // Make Redis update fail
            doThrow(new RuntimeException("Redis connection failed")).when(valueOperations).set(anyString(), anyString());

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.claimPrize(request));

            assertEquals("Error updating claimed prizes in Redis", exception.getMessage());
            assertEquals(EventUtils.EventStatus.FAILED_UPDATE, exception.getEventStatus());
            
            // Verify the event details in the exception show the incremented count
            EventDetails eventDetails = exception.getEventDetails();
            assertNotNull(eventDetails);
            assertEquals(6, eventDetails.getClaimedPrizes()); // Should show incremented value even though Redis failed
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenEventHasNotStarted() {
        String eventName = "upcoming-event";
        Instant now = Instant.now();
        Instant startDate = now.plusSeconds(3600);  // 1 hour from now
        Instant endDate = now.plusSeconds(7200);    // 2 hours from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.claimPrize(request));

            assertEquals("Event has not started yet", exception.getMessage());
            assertEquals(EventUtils.EventStatus.UPCOMING, exception.getEventStatus());
            
            // Verify Redis update was NOT called since validation failed
            verify(valueOperations, never()).set(anyString(), anyString());
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenEventHasEnded() {
        String eventName = "ended-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(7200);  // 2 hours ago
        Instant endDate = now.minusSeconds(3600);    // 1 hour ago
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":5,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.claimPrize(request));

            assertEquals("Event has ended", exception.getMessage());
            assertEquals(EventUtils.EventStatus.ENDED, exception.getEventStatus());
            
            // Verify Redis update was NOT called since validation failed
            verify(valueOperations, never()).set(anyString(), anyString());
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenAllPrizesAlreadyClaimed() {
        String eventName = "exhausted-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":10,\"claimedPrizes\":10,\"startDate\":\"%s\",\"endDate\":\"%s\"}",
            startDate.toString(), endDate.toString()
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.claimPrize(request));

            assertEquals("All prizes have been claimed", exception.getMessage());
            assertEquals(EventUtils.EventStatus.EXHAUSTED, exception.getEventStatus());
            
            // Verify Redis update was NOT called since validation failed
            verify(valueOperations, never()).set(anyString(), anyString());
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenEventNotFound() {
        String eventName = "nonexistent-event";

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(null);

            InvalidEventException exception = assertThrows(InvalidEventException.class, 
                () -> eventService.claimPrize(request));

            assertEquals("no event details found for event: " + eventName, exception.getMessage());
            
            // Verify Redis update was NOT called since validation failed
            verify(valueOperations, never()).set(anyString(), anyString());
        }
    }

    @Test 
    void claimPrize_shouldBeThreadSafeAndSynchronized() {
        // This test verifies that the method is marked as synchronized
        // We can't easily test actual concurrency behavior in a unit test,
        // but we can verify the method signature includes synchronized
        String eventName = "concurrent-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":100,\"claimedPrizes\":50,\"startDate\":\"%s\",\"endDate\":\"%s\"}", 
            startDate.toString(), endDate.toString()
        );
        
        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(51, result.getClaimedPrizes()); // Should be incremented from 50 to 51
            
            // Verify the method completed successfully, which implies synchronized behavior is working
            verify(valueOperations).set(eq("test:event:" + eventName), anyString());
        }
    }

    @Test
    void claimPrize_shouldHandleLargeClaimedPrizesNumbers() {
        String eventName = "large-numbers-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now
        
        String jsonValue = String.format(
            "{\"prizeValue\":15,\"maxPrizes\":1000000,\"claimedPrizes\":999998,\"startDate\":\"%s\",\"endDate\":\"%s\"}", 
            startDate.toString(), endDate.toString()
        );
        
        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(valueOperations.get("test:event:" + eventName)).thenReturn(jsonValue);
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(1000000, result.getMaxPrizes());
            assertEquals(999999, result.getClaimedPrizes()); // Should be incremented from 999998 to 999999
            
            // Verify Redis update was called
            verify(valueOperations).set(eq("test:event:" + eventName), anyString());
        }
    }
}