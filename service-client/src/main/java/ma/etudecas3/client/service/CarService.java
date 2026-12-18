package ma.etudecas3.client.service;

import ma.etudecas3.client.model.CarDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Les trois façons d'appeler service-voiture (partie B du TP).
 */
@Service
public class CarService {

    private static final String PATH = "/api/cars/byClient/{clientId}";

    private final RestTemplate restTemplate;
    private final CarFeignClient feignClient;
    private final WebClient webClient;
    private final String baseUrl;

    public CarService(RestTemplate restTemplate,
                      CarFeignClient feignClient,
                      WebClient.Builder loadBalancedWebClientBuilder,
                      @Value("${car.service.name:service-voiture}") String serviceName) {
        this.restTemplate = restTemplate;
        this.feignClient = feignClient;
        // 使用逻辑服务名而不是 localhost:8081，由服务发现负责解析
        this.baseUrl = "http://" + serviceName;
        this.webClient = loadBalancedWebClientBuilder.baseUrl(baseUrl).build();
    }

    /** B1 — RestTemplate : synchrone classique. */
    public CarDto viaRestTemplate(Long clientId) {
        return restTemplate.getForObject(baseUrl + PATH, CarDto.class, clientId);
    }

    /** B2 — Feign : client déclaratif. */
    public CarDto viaFeign(Long clientId) {
        return feignClient.getCarByClient(clientId);
    }

    /** B3 — WebClient : réactif, utilisé ici en synchrone. */
    public CarDto viaWebClient(Long clientId) {
        return webClient.get()
                .uri(PATH, clientId)
                .retrieve()
                .bodyToMono(CarDto.class)
                // block() 把响应式调用变成同步调用，以便与另外两种方式公平比较
                .block();
    }
}
