package ma.etudecas3.client.config;

import java.time.Duration;

import io.netty.channel.ChannelOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

/**
 * Beans HTTP du Service Client. Les trois clients utilisent les MÊMES
 * timeouts (connect / read) et la MÊME taille de pool (500 connexions)
 * pour être comparés à conditions égales.
 * Les réglages de Feign sont dans application.yml (spring.cloud.openfeign).
 */
@Configuration
public class HttpClientsConfig {

    @Value("${http.connect-timeout-ms:2000}")
    private int connectTimeoutMs;

    @Value("${http.read-timeout-ms:5000}")
    private int readTimeoutMs;

    @Value("${http.max-connections:500}")
    private int maxConnections;

    // @LoadBalanced：让 RestTemplate 能够通过逻辑名称（如 service-voiture）解析到真实地址
    @Bean
    @LoadBalanced
    public RestTemplate restTemplate(RestTemplateBuilder builder) {
        // Sans ce réglage, Apache HttpClient 5 limite à 5 connexions par route :
        // RestTemplate plafonnait à ~155 req/s (voir results/perf-eureka-pool-par-defaut.csv).
        var factory = ClientHttpRequestFactoryBuilder.httpComponents()
                .withConnectionManagerCustomizer(pool -> pool
                        .setMaxConnTotal(maxConnections)
                        .setMaxConnPerRoute(maxConnections));
        return builder
                .requestFactoryBuilder(factory)
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .readTimeout(Duration.ofMillis(readTimeoutMs))
                .build();
    }

    @Bean
    @LoadBalanced
    public WebClient.Builder loadBalancedWebClientBuilder() {
        // 连接池上限设为 500，与 JMeter 最大并发线程数保持一致
        ConnectionProvider pool = ConnectionProvider.builder("service-voiture-pool")
                .maxConnections(maxConnections)
                .pendingAcquireMaxCount(2000)
                .build();
        HttpClient httpClient = HttpClient.create(pool)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                .responseTimeout(Duration.ofMillis(readTimeoutMs));
        return WebClient.builder().clientConnector(new ReactorClientHttpConnector(httpClient));
    }
}
