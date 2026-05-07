package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.egifter.EGifterOrdersRequest;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class EGifterService {
    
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
}