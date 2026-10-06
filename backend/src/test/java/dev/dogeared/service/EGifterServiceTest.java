package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.CurrencyDefaults;
import dev.dogeared.model.PrizeBalance;
import dev.dogeared.model.egifter.EGifterAccountBalance;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class EGifterServiceTest {

    private final ConfigProperties config = new ConfigProperties();
    @SuppressWarnings("unchecked")
    private final RedisTemplate<String, String> redis = mock(RedisTemplate.class);
    private final EGifterService service = org.mockito.Mockito.spy(new EGifterService(config, redis));

    private static EGifterAccountBalance balance(double available, double pending) {
        EGifterAccountBalance b = new EGifterAccountBalance();
        b.setAvailable(available);
        b.setPending(pending);
        return b;
    }

    @Test
    void getPrizeBalances_returnsOneRowPerSupportedCurrencyInOrder() {
        try (MockedStatic<WebClientUtils> web = mockStatic(WebClientUtils.class)) {
            web.when(() -> WebClientUtils.getEGifterBearerToken(any(), any())).thenReturn("tok");
            doReturn(balance(10, 2)).when(service).fetchBalance(eq("tok"), any());

            List<PrizeBalance> result = service.getPrizeBalances();

            assertThat(result).extracting(PrizeBalance::currencyCode)
                .containsExactlyElementsOf(CurrencyDefaults.codes());
            assertThat(result).allSatisfy(b -> {
                assertThat(b.available()).isEqualTo(10.0);
                assertThat(b.pending()).isEqualTo(2.0);
                assertThat(b.isFailed()).isFalse();
            });
        }
    }

    @Test
    void getPrizeBalances_oneFailingCurrencyDoesNotHideTheRest() {
        try (MockedStatic<WebClientUtils> web = mockStatic(WebClientUtils.class)) {
            web.when(() -> WebClientUtils.getEGifterBearerToken(any(), any())).thenReturn("tok");
            doReturn(balance(1, 0)).when(service).fetchBalance(eq("tok"), any());
            doThrow(new RuntimeException("403")).when(service).fetchBalance("tok", "INR");

            List<PrizeBalance> result = service.getPrizeBalances();

            assertThat(result).filteredOn(PrizeBalance::isFailed)
                .extracting(PrizeBalance::currencyCode).containsExactly("INR");
            assertThat(result).filteredOn(b -> !b.isFailed()).hasSize(CurrencyDefaults.codes().size() - 1);
        }
    }

    @Test
    void getPrizeBalances_nullResponseIsAFailedRow() {
        try (MockedStatic<WebClientUtils> web = mockStatic(WebClientUtils.class)) {
            web.when(() -> WebClientUtils.getEGifterBearerToken(any(), any())).thenReturn("tok");
            doReturn(null).when(service).fetchBalance(any(), any());

            assertThat(service.getPrizeBalances()).allMatch(PrizeBalance::isFailed);
        }
    }

    @Test
    void getPrizeBalances_authFailureMarksEveryCurrencyFailed() {
        try (MockedStatic<WebClientUtils> web = mockStatic(WebClientUtils.class)) {
            web.when(() -> WebClientUtils.getEGifterBearerToken(any(), any()))
                .thenThrow(new RuntimeException("no token"));

            List<PrizeBalance> result = service.getPrizeBalances();

            assertThat(result).hasSize(CurrencyDefaults.codes().size()).allMatch(PrizeBalance::isFailed);
        }
    }
}
