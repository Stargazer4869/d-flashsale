package com.example.flashsale.redis;

import org.springframework.stereotype.Component;

@Component
public class RedisKeyFactory {

    private static final String ROOT = "flashsale";

    public String salesSet() {
        return ROOT + ":sales";
    }

    public String saleMeta(String saleId) {
        return salePrefix(saleId) + ":meta";
    }

    public String saleSkus(String saleId) {
        return salePrefix(saleId) + ":skus";
    }

    public String skuMeta(String saleId, String skuId) {
        return skuPrefix(saleId, skuId) + ":meta";
    }

    public String stock(String saleId, String skuId) {
        return skuPrefix(saleId, skuId) + ":stock";
    }

    public String orders(String saleId, String skuId) {
        return skuPrefix(saleId, skuId) + ":orders";
    }

    public String order(String saleId, String skuId, String orderId) {
        return skuPrefix(saleId, skuId) + ":order:" + orderId;
    }

    public String user(String saleId, String skuId, String userId) {
        return skuPrefix(saleId, skuId) + ":user:" + KeyEncoding.encode(userId);
    }

    public String timeouts(String saleId, String skuId) {
        return skuPrefix(saleId, skuId) + ":timeouts";
    }

    public String events(String saleId, String skuId) {
        return skuPrefix(saleId, skuId) + ":events";
    }

    private String salePrefix(String saleId) {
        return ROOT + ":{sale:" + KeyEncoding.encode(saleId) + "}";
    }

    private String skuPrefix(String saleId, String skuId) {
        return ROOT + ":{sale:" + KeyEncoding.encode(saleId) + ":sku:" + KeyEncoding.encode(skuId) + "}";
    }
}
