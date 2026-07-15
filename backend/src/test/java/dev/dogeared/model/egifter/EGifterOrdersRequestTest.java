package dev.dogeared.model.egifter;

import dev.dogeared.model.EventDetails;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the meaning of {@code CurrencyDetails.prizeValue}: it is the eGifter line item's face value,
 * passed through with NO conversion. The admin console's "Prize value" field promises "15 = $15";
 * if anyone ever divided or multiplied by 100 here, that promise (and the money) would be wrong.
 */
class EGifterOrdersRequestTest {

    @Test
    void prizeValueReachesEGifterUnchanged_noCentsConversion() {
        CurrencyDetails usd = new CurrencyDetails();
        usd.seteGifterProductId("MGWGCPB");
        usd.setPrizeValue(15);          // a $15 card

        EventDetails event = new EventDetails();
        event.setCurrencies(Map.of("USD", usd));

        EGifterOrdersRequest request =
            EGifterOrdersRequest.oneRewardsChoiceCard(event, "USD", "po-1");

        assertThat(request.getLineItems()).singleElement()
            .satisfies(item -> {
                assertThat(item.getValue()).isEqualTo(15);   // not 1500
                assertThat(item.getProductId()).isEqualTo("MGWGCPB");
                assertThat(item.getQuantity()).isEqualTo(1);
            });
    }
}
