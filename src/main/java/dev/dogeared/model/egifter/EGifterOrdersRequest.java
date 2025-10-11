package dev.dogeared.model.egifter;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.dogeared.model.EventDetails;

import java.util.List;

public class EGifterOrdersRequest {
    @JsonProperty("type")
    private String type;
    
    @JsonProperty("lineItems")
    private List<LineItem> lineItems;
    
    @JsonProperty("poNumber")
    private String poNumber;


    public static EGifterOrdersRequest oneRewardsChoiceCard(
        EventDetails eventDetails, String currency, String poNumber
    ) {
        if (eventDetails == null || eventDetails.getCurrencies() == null) {
            throw new IllegalArgumentException("EventDetails and currencies must not be null");
        }

        EventDetails.CurrencyDetails currencyDetails = eventDetails.getCurrencies().get(currency);
        if (currencyDetails == null) {
            throw new IllegalArgumentException("Currency not found in EventDetails: " + currency);
        }

        String productId = currencyDetails.geteGifterProductId();
        Integer prizeValue = currencyDetails.getPrizeValue();
        String culture = currencyDetails.getCulture();

        if (productId == null || productId.trim().isEmpty()) {
            throw new IllegalArgumentException("Product ID not configured for currency: " + currency);
        }
        if (prizeValue == null || prizeValue <= 0) {
            throw new IllegalArgumentException("Prize value not configured for currency: " + currency);
        }

        EGifterOrdersRequest eGifterOrdersRequest = new EGifterOrdersRequest();
        eGifterOrdersRequest.setType("links");
        eGifterOrdersRequest.setPoNumber(poNumber);

        LineItem lineItem = new LineItem();
        eGifterOrdersRequest.setLineItems(List.of(lineItem));
        lineItem.setProductId(productId);
        lineItem.setValue(prizeValue);
        lineItem.setCulture(culture);
        lineItem.setQuantity(1);

        return eGifterOrdersRequest;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public List<LineItem> getLineItems() {
        return lineItems;
    }

    public void setLineItems(List<LineItem> lineItems) {
        this.lineItems = lineItems;
    }

    public String getPoNumber() {
        return poNumber;
    }

    public void setPoNumber(String poNumber) {
        this.poNumber = poNumber;
    }

    public static class LineItem {
        @JsonProperty("productId")
        private String productId;
        
        @JsonProperty("value")
        private Integer value;
        
        @JsonProperty("quantity")
        private Integer quantity;

        @JsonProperty("culture")
        private  String culture = "en-US";

        public String getProductId() {
            return productId;
        }

        public void setProductId(String productId) {
            this.productId = productId;
        }

        public Integer getValue() {
            return value;
        }

        public void setValue(Integer value) {
            this.value = value;
        }

        public Integer getQuantity() {
            return quantity;
        }

        public void setQuantity(Integer quantity) {
            this.quantity = quantity;
        }

        public String getCulture() {
            return culture;
        }

        public void setCulture(String culture) {
            this.culture = culture;
        }
    }
}