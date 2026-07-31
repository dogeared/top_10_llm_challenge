package dev.dogeared.model.egifter;

import dev.dogeared.model.egifter.EGifterOrdersResponse.ClaimData;
import dev.dogeared.model.egifter.EGifterOrdersResponse.LineItem;
import dev.dogeared.model.egifter.EGifterOrdersResponse.Personalization;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EGifterOrdersResponseTest {

    @Test
    void newInstance_hasAllNullFields() {
        EGifterOrdersResponse response = new EGifterOrdersResponse();
        assertNull(response.getCurrencyCode());
        assertNull(response.getDate());
        assertNull(response.getId());
        assertNull(response.getLineItems());
        assertNull(response.getPoNumber());
        assertNull(response.getStatus());
        assertNull(response.getTimestamp());
        assertNull(response.getType());
    }

    @Test
    void setters_updateEachTopLevelField() {
        EGifterOrdersResponse response = new EGifterOrdersResponse();
        LineItem lineItem = new LineItem();
        List<LineItem> lineItems = List.of(lineItem);

        response.setCurrencyCode("USD");
        response.setDate("2026-05-07");
        response.setId("order-1");
        response.setLineItems(lineItems);
        response.setPoNumber("PO-1");
        response.setStatus("COMPLETE");
        response.setTimestamp("2026-05-07T00:00:00Z");
        response.setType("links");

        assertEquals("USD", response.getCurrencyCode());
        assertEquals("2026-05-07", response.getDate());
        assertEquals("order-1", response.getId());
        assertEquals(lineItems, response.getLineItems());
        assertEquals("PO-1", response.getPoNumber());
        assertEquals("COMPLETE", response.getStatus());
        assertEquals("2026-05-07T00:00:00Z", response.getTimestamp());
        assertEquals("links", response.getType());
    }

    @Test
    void lineItem_newInstance_hasAllNullFields() {
        LineItem item = new LineItem();
        assertNull(item.getClaimData());
        assertNull(item.getCost());
        assertNull(item.getCulture());
        assertNull(item.getId());
        assertNull(item.getPersonalization());
        assertNull(item.getProductId());
        assertNull(item.getQuantity());
        assertNull(item.getStatus());
        assertNull(item.getValue());
    }

    @Test
    void lineItem_setters_updateEachField() {
        LineItem item = new LineItem();
        ClaimData claimData = new ClaimData();
        List<ClaimData> claimDataList = List.of(claimData);
        Personalization personalization = new Personalization();

        item.setClaimData(claimDataList);
        item.setCost(9.99);
        item.setCulture("en-US");
        item.setId("li-1");
        item.setPersonalization(personalization);
        item.setProductId("MGWGCPB");
        item.setQuantity(2);
        item.setStatus("SHIPPED");
        item.setValue(15.0);

        assertEquals(claimDataList, item.getClaimData());
        assertEquals(9.99, item.getCost());
        assertEquals("en-US", item.getCulture());
        assertEquals("li-1", item.getId());
        assertEquals(personalization, item.getPersonalization());
        assertEquals("MGWGCPB", item.getProductId());
        assertEquals(2, item.getQuantity());
        assertEquals("SHIPPED", item.getStatus());
        assertEquals(15.0, item.getValue());
    }

    @Test
    void claimData_newInstance_hasAllNullFields() {
        ClaimData claimData = new ClaimData();
        assertNull(claimData.getClaimLink());
        assertNull(claimData.getClaimLinkChallengeAnswer());
        assertNull(claimData.getId());
    }

    @Test
    void claimData_setters_updateEachField() {
        ClaimData claimData = new ClaimData();
        claimData.setClaimLink("https://e.gift/claim");
        claimData.setClaimLinkChallengeAnswer("answer");
        claimData.setId("cd-1");

        assertEquals("https://e.gift/claim", claimData.getClaimLink());
        assertEquals("answer", claimData.getClaimLinkChallengeAnswer());
        assertEquals("cd-1", claimData.getId());
    }

    @Test
    void personalization_newInstance_hasAllNullFields() {
        Personalization personalization = new Personalization();
        assertNull(personalization.getDeliveryDate());
        assertNull(personalization.getFromEmail());
        assertNull(personalization.getFromName());
        assertNull(personalization.getTo());
    }

    @Test
    void personalization_setters_updateEachField() {
        Personalization personalization = new Personalization();
        personalization.setDeliveryDate("2026-05-07");
        personalization.setFromEmail("from@example.com");
        personalization.setFromName("Snyk");
        personalization.setTo("to@example.com");

        assertEquals("2026-05-07", personalization.getDeliveryDate());
        assertEquals("from@example.com", personalization.getFromEmail());
        assertEquals("Snyk", personalization.getFromName());
        assertEquals("to@example.com", personalization.getTo());
    }
}
