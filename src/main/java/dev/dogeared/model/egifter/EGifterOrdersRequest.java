package dev.dogeared.model.egifter;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public class EGifterOrdersRequest {
    @JsonProperty("type")
    private String type;
    
    @JsonProperty("lineItems")
    private List<LineItem> lineItems;
    
    @JsonProperty("poNumber")
    private String poNumber;

    public static EGifterOrdersRequest oneRewardsChoiceCard(Integer value, String poNumber) {
        //{"type": "links", "lineItems": [{"productId":"MGWGCPB", "value":15, "quantity":1}], "poNumber": "TEST-456"}
        EGifterOrdersRequest eGifterOrdersRequest = new EGifterOrdersRequest();
        eGifterOrdersRequest.setType("links");
        eGifterOrdersRequest.setPoNumber(poNumber);

        LineItem lineItem = new LineItem();
        eGifterOrdersRequest.setLineItems(List.of(lineItem));
        lineItem.setProductId("MGWGCPB");
        lineItem.setValue(value);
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
    }
}