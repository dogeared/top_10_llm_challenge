package dev.dogeared.exception;

import dev.dogeared.model.EventDetails;
import dev.dogeared.service.EventUtils;

public class InvalidEventException extends RuntimeException {

    private EventUtils.EventStatus eventStatus;
    private EventDetails eventDetails;

    public InvalidEventException(String message, EventUtils.EventStatus eventStatus, EventDetails eventDetails) {
        super(message);
        this.eventStatus = eventStatus;
        this.eventDetails = eventDetails;
    }

    public InvalidEventException(String message) {
        super(message);
        this.eventStatus = EventUtils.EventStatus.INVALID;
        this.eventDetails = null;
    }

    public EventUtils.EventStatus getEventStatus() {
        return eventStatus;
    }

    public EventDetails getEventDetails() {
        return eventDetails;
    }
}
