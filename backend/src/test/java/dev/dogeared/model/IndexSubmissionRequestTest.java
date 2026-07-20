package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IndexSubmissionRequestTest {

    @Test
    void no_args_constructor_leaves_fields_null() {
        IndexSubmissionRequest request = new IndexSubmissionRequest();
        assertNull(request.getToken());
        assertNull(request.getOrderedList());
    }

    @Test
    void all_args_constructor_populates_every_field() {
        List<Integer> orderedList = Arrays.asList(0, 1, 2);
        IndexSubmissionRequest request = new IndexSubmissionRequest("tok-1", orderedList);

        assertEquals("tok-1", request.getToken());
        assertEquals(orderedList, request.getOrderedList());
    }

    @Test
    void setters_update_each_field() {
        IndexSubmissionRequest request = new IndexSubmissionRequest();
        List<Integer> orderedList = Arrays.asList(3, 4, 5);

        request.setToken("tok-2");
        request.setOrderedList(orderedList);

        assertEquals("tok-2", request.getToken());
        assertEquals(orderedList, request.getOrderedList());
    }
}
