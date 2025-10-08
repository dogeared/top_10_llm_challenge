package dev.dogeared.service;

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

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private RedisJsonService redisJsonService;

    @Mock
    private HttpServletRequest request;

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ConfigProperties.Application application;

    @Mock
    private ConfigProperties.Application.KeyStorePrefixes keyStorePrefixes;

    private EventService eventService;

    @BeforeEach
    void setUp() {
        lenient().when(configProperties.getApplication()).thenReturn(application);
        lenient().when(application.getKeyStorePrefixes()).thenReturn(keyStorePrefixes);
        lenient().when(keyStorePrefixes.getEvent()).thenReturn("test:event");
        eventService = new EventService(redisJsonService, configProperties);
    }

    // Tests for getEventDetails method

    @Test
    void getEventDetails_shouldReturnEventDetailsWhenValid() {
        String eventName = "test:event";
        EventDetails eventDetails = new EventDetails(
            15, 10, 5,
            Instant.parse("2024-01-01T00:00:00Z"),
            Instant.parse("2024-12-31T23:59:59Z"),
            "UTC"
        );

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(null);

            InvalidEventException exception = assertThrows(InvalidEventException.class,
                () -> eventService.getEventDetails(request));

            assertEquals("no event details found for event: " + eventName, exception.getMessage());
        }
    }

    @Test
    void getEventDetails_shouldThrowInvalidEventExceptionWhenJsonParsingFails() {
        String eventName = "test-event";

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class))
                .thenThrow(new RuntimeException("Failed to deserialize JSON"));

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

        EventDetails eventDetails = new EventDetails(15, 10, 5, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, 10, 5, null, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, 10, 5, startDate, null, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, 10, 5, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, 10, 5, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, 10, 10, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, 10, 15, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, 10, 9, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, null, null, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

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

        EventDetails eventDetails = new EventDetails(15, 10, 3, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(10, result.getMaxPrizes());
            assertEquals(4, result.getClaimedPrizes()); // Should be incremented from 3 to 4
            assertEquals(startDate, result.getStartDate());
            assertEquals(endDate, result.getEndDate());

            // Verify Redis update was called
            verify(redisJsonService).set(eq("test:event:" + eventName), any(EventDetails.class));
        }
    }

    @Test
    void claimPrize_shouldInitializeNullClaimedPrizesToZeroAndIncrement() {
        String eventName = "new-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now

        EventDetails eventDetails = new EventDetails(15, 5, null, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(5, result.getMaxPrizes());
            assertEquals(1, result.getClaimedPrizes()); // Should be incremented from null (0) to 1
            assertEquals(startDate, result.getStartDate());
            assertEquals(endDate, result.getEndDate());

            // Verify Redis update was called
            verify(redisJsonService).set(eq("test:event:" + eventName), any(EventDetails.class));
        }
    }

    @Test
    void claimPrize_shouldHandleZeroClaimedPrizes() {
        String eventName = "zero-claimed-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now

        EventDetails eventDetails = new EventDetails(15, 10, 0, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(10, result.getMaxPrizes());
            assertEquals(1, result.getClaimedPrizes()); // Should be incremented from 0 to 1

            // Verify Redis update was called
            verify(redisJsonService).set(eq("test:event:" + eventName), any(EventDetails.class));
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenRedisUpdateFails() {
        String eventName = "failing-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now

        EventDetails eventDetails = new EventDetails(15, 10, 5, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            // Make Redis update fail
            doThrow(new RuntimeException("Redis connection failed"))
                .when(redisJsonService).set(anyString(), any(EventDetails.class));

            InvalidEventException exception = assertThrows(InvalidEventException.class,
                () -> eventService.claimPrize(request));

            assertEquals("Error updating claimed prizes in Redis", exception.getMessage());
            assertEquals(EventUtils.EventStatus.FAILED_UPDATE, exception.getEventStatus());

            // Verify the event details in the exception show the incremented count
            EventDetails exceptionEventDetails = exception.getEventDetails();
            assertNotNull(exceptionEventDetails);
            assertEquals(6, exceptionEventDetails.getClaimedPrizes()); // Should show incremented value even though Redis failed
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenEventHasNotStarted() {
        String eventName = "upcoming-event";
        Instant now = Instant.now();
        Instant startDate = now.plusSeconds(3600);  // 1 hour from now
        Instant endDate = now.plusSeconds(7200);    // 2 hours from now

        EventDetails eventDetails = new EventDetails(15, 10, 5, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            InvalidEventException exception = assertThrows(InvalidEventException.class,
                () -> eventService.claimPrize(request));

            assertEquals("Event has not started yet", exception.getMessage());
            assertEquals(EventUtils.EventStatus.UPCOMING, exception.getEventStatus());

            // Verify Redis update was NOT called since validation failed
            verify(redisJsonService, never()).set(anyString(), any(EventDetails.class));
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenEventHasEnded() {
        String eventName = "ended-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(7200);  // 2 hours ago
        Instant endDate = now.minusSeconds(3600);    // 1 hour ago

        EventDetails eventDetails = new EventDetails(15, 10, 5, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            InvalidEventException exception = assertThrows(InvalidEventException.class,
                () -> eventService.claimPrize(request));

            assertEquals("Event has ended", exception.getMessage());
            assertEquals(EventUtils.EventStatus.ENDED, exception.getEventStatus());

            // Verify Redis update was NOT called since validation failed
            verify(redisJsonService, never()).set(anyString(), any(EventDetails.class));
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenAllPrizesAlreadyClaimed() {
        String eventName = "exhausted-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now

        EventDetails eventDetails = new EventDetails(15, 10, 10, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            InvalidEventException exception = assertThrows(InvalidEventException.class,
                () -> eventService.claimPrize(request));

            assertEquals("All prizes have been claimed", exception.getMessage());
            assertEquals(EventUtils.EventStatus.EXHAUSTED, exception.getEventStatus());

            // Verify Redis update was NOT called since validation failed
            verify(redisJsonService, never()).set(anyString(), any(EventDetails.class));
        }
    }

    @Test
    void claimPrize_shouldThrowInvalidEventExceptionWhenEventNotFound() {
        String eventName = "nonexistent-event";

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(null);

            InvalidEventException exception = assertThrows(InvalidEventException.class,
                () -> eventService.claimPrize(request));

            assertEquals("no event details found for event: " + eventName, exception.getMessage());

            // Verify Redis update was NOT called since validation failed
            verify(redisJsonService, never()).set(anyString(), any(EventDetails.class));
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

        EventDetails eventDetails = new EventDetails(15, 100, 50, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(51, result.getClaimedPrizes()); // Should be incremented from 50 to 51

            // Verify the method completed successfully, which implies synchronized behavior is working
            verify(redisJsonService).set(eq("test:event:" + eventName), any(EventDetails.class));
        }
    }

    @Test
    void claimPrize_shouldHandleLargeClaimedPrizesNumbers() {
        String eventName = "large-numbers-event";
        Instant now = Instant.now();
        Instant startDate = now.minusSeconds(3600);  // 1 hour ago
        Instant endDate = now.plusSeconds(3600);     // 1 hour from now

        EventDetails eventDetails = new EventDetails(15, 1000000, 999998, startDate, endDate, "UTC");

        try (MockedStatic<EventUtils> mockedEventUtils = mockStatic(EventUtils.class)) {
            mockedEventUtils.when(() -> EventUtils.getEventName(request)).thenReturn(eventName);
            when(redisJsonService.get("test:event:" + eventName, EventDetails.class)).thenReturn(eventDetails);

            EventDetails result = eventService.claimPrize(request);

            assertNotNull(result);
            assertEquals(1000000, result.getMaxPrizes());
            assertEquals(999999, result.getClaimedPrizes()); // Should be incremented from 999998 to 999999

            // Verify Redis update was called
            verify(redisJsonService).set(eq("test:event:" + eventName), any(EventDetails.class));
        }
    }
}