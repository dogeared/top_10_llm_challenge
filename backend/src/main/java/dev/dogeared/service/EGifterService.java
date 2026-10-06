package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.CurrencyDefaults;
import dev.dogeared.model.PrizeBalance;
import dev.dogeared.model.egifter.EGifterAccountBalance;
import dev.dogeared.model.egifter.EGifterOrdersRequest;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class EGifterService {

    private static final Logger log = LoggerFactory.getLogger(EGifterService.class);

    private final ConfigProperties configProperties;
    private final RedisTemplate<String, String> redisTemplate;

    public EGifterService(ConfigProperties configProperties, RedisTemplate<String, String> redisTemplate) {
        this.configProperties = configProperties;
        this.redisTemplate = redisTemplate;
    }

    public EGifterOrdersResponse createOrder(EGifterOrdersRequest ordersRequest) {
        String bearerToken = WebClientUtils.getEGifterBearerToken(configProperties, redisTemplate);

        EGifterOrdersResponse egifterOrdersResponse =
            WebClientUtils.createEGifterOrder(bearerToken, ordersRequest, configProperties);

        return egifterOrdersResponse;
    }

    /**
     * Balance for every currency we can buy prizes in, in {@link CurrencyDefaults#codes()} order.
     *
     * <p>eGifter answers one currency per call, so the lookups run in parallel (a sequential sweep
     * of eight calls would make the admin tab crawl). A currency that fails -- typically one the
     * account holds no funds in -- comes back as a failed row instead of failing the whole sweep.
     */
    public List<PrizeBalance> getPrizeBalances() {
        String bearerToken;
        try {
            bearerToken = WebClientUtils.getEGifterBearerToken(configProperties, redisTemplate);
        } catch (RuntimeException e) {
            log.warn("Could not authenticate with eGifter to read balances", e);
            return CurrencyDefaults.codes().stream()
                .map(code -> PrizeBalance.failed(code, "eGifter authentication failed"))
                .toList();
        }

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<PrizeBalance>> lookups = CurrencyDefaults.codes().stream()
                .map(code -> CompletableFuture.supplyAsync(() -> lookupBalance(bearerToken, code), executor))
                .toList();
            return lookups.stream().map(CompletableFuture::join).toList();
        }
    }

    /** Seam for tests: static mocks are thread-local, so they can't reach the parallel lookups. */
    EGifterAccountBalance fetchBalance(String bearerToken, String currencyCode) {
        return WebClientUtils.getEGifterAccountBalance(bearerToken, currencyCode, configProperties);
    }

    private PrizeBalance lookupBalance(String bearerToken, String currencyCode) {
        try {
            EGifterAccountBalance balance = fetchBalance(bearerToken, currencyCode);
            if (balance == null) {
                return PrizeBalance.failed(currencyCode, "Empty response from eGifter");
            }
            return PrizeBalance.of(currencyCode, balance.getAvailable(), balance.getPending());
        } catch (RuntimeException e) {
            log.warn("eGifter balance lookup failed for {}", currencyCode, e);
            return PrizeBalance.failed(currencyCode, "Lookup failed");
        }
    }
}
