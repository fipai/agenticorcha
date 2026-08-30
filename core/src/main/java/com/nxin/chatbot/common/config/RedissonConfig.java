package com.nxin.chatbot.common.config;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.codec.JsonJacksonCodec;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
public class RedissonConfig {
    @Value("${spring.data.redis.host:127.0.0.1}")
    private String host;
    @Value("${spring.data.redis.port:6379}")
    private String port;
    @Value("${spring.data.redis.password:}")
    private String password;
    @Value("${spring.data.redis.database:0}")
    private int database;
//    @Bean
//    public RedissonClient redissonClient() {
//        String addressUrl = String.format("redis://%s:%s", host, port);
//        Config config = new Config();
//        config.useSingleServer()
//                .setAddress(addressUrl)
//                .setPassword(password)
//                .setDatabase(database);
//        redissonClient初始化日志
//        return Redisson.create(config);
//    }
    @Bean
    public RedissonClient redissonClient() {
        Config config = new Config();
        // 单节点
        SingleServerConfig singleServerConfig = config.useSingleServer();
        singleServerConfig.setAddress("redis://" + host + ":" + port);
        if (StringUtils.hasText(password)) {
            singleServerConfig.setPassword(password);
        }
        //增大订阅连接池大小 默认50
        singleServerConfig.setSubscriptionConnectionPoolSize(200);
        //每个链接订阅数量 默认5
        singleServerConfig.setSubscriptionsPerConnection(10);
        //空闲连接超时时间（毫秒） 默认10000
//        singleServerConfig.setIdleConnectionTimeout(60000);
        //普通命令链接池数量 默认64
        singleServerConfig.setConnectionPoolSize(128);
        // 使用json序列化方式
        ObjectMapper objectMapper = new ObjectMapper();
        //忽略value为null 时 key的输出
        objectMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        objectMapper.disable(SerializationFeature.INDENT_OUTPUT);
        objectMapper.registerModule(new JavaTimeModule());
        SimpleModule module = new SimpleModule();
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(Long.TYPE, ToStringSerializer.instance);
        objectMapper.registerModule(module);
        objectMapper.setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.ANY);
        config.setCodec(new JsonJacksonCodec(objectMapper));
        return Redisson.create(config);
    }
}
