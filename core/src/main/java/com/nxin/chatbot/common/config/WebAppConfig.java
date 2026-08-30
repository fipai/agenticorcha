package com.nxin.chatbot.common.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.mall.client.NewxMemberApiClient;
import com.nxin.chatbot.mall.filter.MallAuthFilter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;


/**
 * @author sunlingjun
 * @date 2022-06-30
 */
@Configuration
public class WebAppConfig implements WebMvcConfigurer {
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        //添加映射路径
        registry.addMapping("/**")
                //放行哪些原始域
                .allowedOriginPatterns("*")
                //是否发送Cookie信息
                .allowCredentials(true)
                //放行哪些原始域(请求方式)
                .allowedMethods("GET", "POST")
                //放行哪些原始域(头部信息)
                .allowedHeaders("*")
                //暴露哪些头部信息（因为跨域访问默认不能获取全部头部信息）
                .exposedHeaders("Header1", "Header2");
    }

    private CorsConfiguration buildConfig() {
        CorsConfiguration corsConfiguration = new CorsConfiguration();
        // 1允许域名使用
        corsConfiguration.addAllowedOriginPattern("*");
        corsConfiguration.addAllowedOrigin("null");
        corsConfiguration.addAllowedOrigin("http://localhost");
        corsConfiguration.addAllowedOrigin("https://liveui.t.nxin.com");
        corsConfiguration.addAllowedOrigin("https://liveui.t.nxin.com:80");
        corsConfiguration.addAllowedOrigin("http://liveui.t.nxin.com");
        corsConfiguration.addAllowedOrigin("http://liveui.t.nxin.com:80");
        corsConfiguration.addAllowedOrigin("https://bms.t.nxin.com");
        corsConfiguration.addAllowedOrigin("https://bms.t.nxin.com:80");
        corsConfiguration.addAllowedOrigin("https://bms.p.nxin.com");
        corsConfiguration.addAllowedOrigin("https://bms.nxin.com");
        corsConfiguration.addAllowedOrigin("http://bms.t.nxin.com");
        corsConfiguration.addAllowedOrigin("http://bms.p.nxin.com");
        corsConfiguration.addAllowedOrigin("http://bms.nxin.com");
        corsConfiguration.addAllowedOrigin("https://home.t.nxin.com");
        corsConfiguration.addAllowedOrigin("https://home.p.nxin.com");
        corsConfiguration.addAllowedOrigin("https://home.nxin.com");
        // 2允许任何头
        corsConfiguration.addAllowedHeader("*");
        // 3允许任何方法（post、get等）
        corsConfiguration.addAllowedMethod("*");
        corsConfiguration.setAllowCredentials(true);
        // 4.解决跨域请求两次，预检请求的有效期，单位为秒
        corsConfiguration.setMaxAge(1800L);
        return corsConfiguration;
    }

    @Bean
    public CorsFilter corsFilter() {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", buildConfig());
        return new CorsFilter(source);
    }

    @Bean
    public MallAuthFilter mallAuthFilter(NewxMemberApiClient newxMemberApiClient, RedisService redisService) {
        return new MallAuthFilter(newxMemberApiClient, redisService);
    }

    @Bean
    public FilterRegistrationBean<MallAuthFilter> mallAuthFilterRegistration(MallAuthFilter mallAuthFilter) {
        FilterRegistrationBean<MallAuthFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(mallAuthFilter);
        registration.addUrlPatterns("/api/ex/*");
        registration.setName("mallAuthFilter");
//        registration.setOrder(0);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<CorsFilter> filterDemo4Registration() {
        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(corsFilter());
        registration.addUrlPatterns("/*");
        registration.addInitParameter("paramName", "paramValue");
        registration.setName("corsFilter");
        registration.setOrder(1);
        return registration;
    }

    @Bean("customizeObjectMapper")
    @Primary
    @ConditionalOnMissingBean(ObjectMapper.class)
    public ObjectMapper jacksonObjectMapper(Jackson2ObjectMapperBuilder builder) {
        ObjectMapper objectMapper = builder.createXmlMapper(false).build();
        //忽略value为null 时 key的输出
        objectMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        //禁用在反序列化时对未知属性的处理。这样，如果JSON中包含未知属性，将不会抛出异常。
//        objectMapper.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        // 美化输出
//        objectMapper.enable(SerializationFeature.INDENT_OUTPUT);
        //序列换成json时,将所有的long变成string 因为js中得数字类型不能包含所有的java long值
        SimpleModule module = new SimpleModule();
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(Long.TYPE, ToStringSerializer.instance);
        objectMapper.registerModule(module);
        return objectMapper;
    }
}


