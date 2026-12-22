package com.rawchen.blog.config;

import org.apache.http.client.config.RequestConfig;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.conn.PoolingHttpClientConnectionManager;
import org.apache.http.impl.client.HttpClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * HTTP 客户端配置
 * <p>
 * 提供带连接池与超时的 RestTemplate，避免每次请求新建连接、慢源无限期挂起线程
 *
 * @author RawChen
 */
@Configuration
public class HttpClientConfig {

    /**
     * 连接池最大总连接数
     */
    private static final int MAX_TOTAL_CONNECTIONS = 10;

    /**
     * 单个路由最大连接数
     */
    private static final int MAX_PER_ROUTE_CONNECTIONS = 5;

    /**
     * 连接超时(毫秒)
     */
    private static final int CONNECT_TIMEOUT = 15000;

    /**
     * 读取超时(毫秒)
     */
    private static final int READ_TIMEOUT = 30000;

    /**
     * 从连接池取连接的等待超时(毫秒)
     */
    private static final int CONNECTION_REQUEST_TIMEOUT = 15000;

    @Bean
    public RestTemplate restTemplate() {
        PoolingHttpClientConnectionManager connectionManager = new PoolingHttpClientConnectionManager();
        connectionManager.setMaxTotal(MAX_TOTAL_CONNECTIONS);
        connectionManager.setDefaultMaxPerRoute(MAX_PER_ROUTE_CONNECTIONS);
        connectionManager.setValidateAfterInactivity(30000);

        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectTimeout(CONNECT_TIMEOUT)
                .setSocketTimeout(READ_TIMEOUT)
                .setConnectionRequestTimeout(CONNECTION_REQUEST_TIMEOUT)
                .build();

        HttpClientBuilder builder = HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .setUserAgent("Mozilla/5.0 (compatible; RawChenBlog/1.0; +https://rawchen.com)")
                .disableAutomaticRetries();

        HttpComponentsClientHttpRequestFactory factory =
                new HttpComponentsClientHttpRequestFactory(builder.build());
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);

        return new RestTemplate(factory);
    }
}
