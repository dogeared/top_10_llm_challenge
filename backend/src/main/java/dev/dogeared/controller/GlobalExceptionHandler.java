package dev.dogeared.controller;

import dev.dogeared.exception.ChatbotException;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.EventDetails;
import dev.dogeared.service.DateFormatter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidEventException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidEventException(InvalidEventException e) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", e.getMessage());
        response.put("eventStatus", e.getEventStatus());

        if (e.getEventDetails() != null) {
            EventDetails details = e.getEventDetails();
            List<String> eventDetailsList = new ArrayList<>();
            eventDetailsList.add(
                "Start Date: " + DateFormatter.formatInstant(details.getStartDate(), details.getTimezone())
            );
            eventDetailsList.add(
                "End Date: " + DateFormatter.formatInstant(details.getEndDate(), details.getTimezone())
            );
            eventDetailsList.add("Timezone: " + details.getTimezone());
            if (!details.isPrizeless()) {
                eventDetailsList.add("Max Prizes: " + details.getMaxPrizes());
                eventDetailsList.add("Claimed Prizes: " + details.getClaimedPrizes());
            }
            eventDetailsList.add("Terms and Conditions: " + details.getTermsAndConditionsUrl());
            eventDetailsList.add("Support: " + details.getSupportUrl());
            response.put("eventDetails", eventDetailsList);
        }

        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(VerificationException.class)
    public ResponseEntity<Map<String, Object>> handleVerificationException(VerificationException e) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", e.getMessage());
        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(ChatbotException.class)
    public ResponseEntity<Map<String, Object>> handleChatbotException(ChatbotException e) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", e.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(response);
    }
}
