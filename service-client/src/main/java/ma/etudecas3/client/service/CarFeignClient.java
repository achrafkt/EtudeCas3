package ma.etudecas3.client.service;

import ma.etudecas3.client.model.CarDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Client déclaratif (étape B2) : aucune construction d'URL, aucune logique
 * HTTP bas niveau. Le nom logique est résolu par Eureka/Consul.
 */
@FeignClient(name = "${car.service.name:service-voiture}")
public interface CarFeignClient {

    @GetMapping("/api/cars/byClient/{clientId}")
    CarDto getCarByClient(@PathVariable("clientId") Long clientId);
}
