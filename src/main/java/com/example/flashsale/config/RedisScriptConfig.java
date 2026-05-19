package com.example.flashsale.config;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;

@Configuration
public class RedisScriptConfig {

    @Bean
    DefaultRedisScript<List> purchaseAttemptScript() {
        return script("lua/purchase_attempt.lua");
    }

    @Bean
    DefaultRedisScript<List> paymentCallbackScript() {
        return script("lua/payment_callback.lua");
    }

    @Bean
    DefaultRedisScript<List> expireOrderScript() {
        return script("lua/expire_order.lua");
    }

    private DefaultRedisScript<List> script(String path) {
        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setScriptSource(new ResourceScriptSource(new ClassPathResource(path)));
        script.setResultType(List.class);
        return script;
    }
}
