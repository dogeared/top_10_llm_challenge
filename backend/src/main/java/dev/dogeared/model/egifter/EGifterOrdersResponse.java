package dev.dogeared.model.egifter;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public class EGifterOrdersResponse {
    @JsonProperty("currencyCode")
    private String currencyCode;
    
    @JsonProperty("date")
    private String date;
    
    @JsonProperty("id")
    private String id;
    
    @JsonProperty("lineItems")
    private List<LineItem> lineItems;
    
    @JsonProperty("poNumber")
    private String poNumber;
    
    @JsonProperty("status")
    private String status;
    
    @JsonProperty("timestamp")
    private String timestamp;
    
    @JsonProperty("type")
    private String type;

    public String getCurrencyCode() {
        return currencyCode;
    }

    public void setCurrencyCode(String currencyCode) {
        this.currencyCode = currencyCode;
    }

    public String getDate() {
        return date;
    }

    public void setDate(String date) {
        this.date = date;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public static class LineItem {
        @JsonProperty("claimData")
        private List<ClaimData> claimData;
        
        @JsonProperty("cost")
        private Double cost;
        
        @JsonProperty("culture")
        private String culture;
        
        @JsonProperty("id")
        private String id;
        
        @JsonProperty("personalization")
        private Personalization personalization;
        
        @JsonProperty("productId")
        private String productId;
        
        @JsonProperty("quantity")
        private Integer quantity;
        
        @JsonProperty("status")
        private String status;
        
        @JsonProperty("value")
        private Double value;

        public List<ClaimData> getClaimData() {
            return claimData;
        }

        public void setClaimData(List<ClaimData> claimData) {
            this.claimData = claimData;
        }

        public Double getCost() {
            return cost;
        }

        public void setCost(Double cost) {
            this.cost = cost;
        }

        public String getCulture() {
            return culture;
        }

        public void setCulture(String culture) {
            this.culture = culture;
        }

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public Personalization getPersonalization() {
            return personalization;
        }

        public void setPersonalization(Personalization personalization) {
            this.personalization = personalization;
        }

        public String getProductId() {
            return productId;
        }

        public void setProductId(String productId) {
            this.productId = productId;
        }

        public Integer getQuantity() {
            return quantity;
        }

        public void setQuantity(Integer quantity) {
            this.quantity = quantity;
        }

        public String getStatus() {
            return status;
        }

        public void setStatus(String status) {
            this.status = status;
        }

        public Double getValue() {
            return value;
        }

        public void setValue(Double value) {
            this.value = value;
        }
    }

    public static class ClaimData {
        @JsonProperty("claimLink")
        private String claimLink;
        
        @JsonProperty("claimLinkChallengeAnswer")
        private String claimLinkChallengeAnswer;
        
        @JsonProperty("id")
        private String id;

        public String getClaimLink() {
            return claimLink;
        }

        public void setClaimLink(String claimLink) {
            this.claimLink = claimLink;
        }

        public String getClaimLinkChallengeAnswer() {
            return claimLinkChallengeAnswer;
        }

        public void setClaimLinkChallengeAnswer(String claimLinkChallengeAnswer) {
            this.claimLinkChallengeAnswer = claimLinkChallengeAnswer;
        }

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }
    }

    public static class Personalization {
        @JsonProperty("deliveryDate")
        private String deliveryDate;
        
        @JsonProperty("fromEmail")
        private String fromEmail;
        
        @JsonProperty("fromName")
        private String fromName;
        
        @JsonProperty("to")
        private String to;

        public String getDeliveryDate() {
            return deliveryDate;
        }

        public void setDeliveryDate(String deliveryDate) {
            this.deliveryDate = deliveryDate;
        }

        public String getFromEmail() {
            return fromEmail;
        }

        public void setFromEmail(String fromEmail) {
            this.fromEmail = fromEmail;
        }

        public String getFromName() {
            return fromName;
        }

        public void setFromName(String fromName) {
            this.fromName = fromName;
        }

        public String getTo() {
            return to;
        }

        public void setTo(String to) {
            this.to = to;
        }
    }
}