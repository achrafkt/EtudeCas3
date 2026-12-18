package ma.etudecas3.client;

import static org.assertj.core.api.Assertions.assertThat;

import ma.etudecas3.client.model.CarDto;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Vérifie que RestTemplate, Feign et WebClient renvoient le même JSON.
 * Un faux service-voiture est exposé dans le même contexte, et la liste
 * statique de découverte pointe "service-voiture" vers lui.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
        "server.port=18082",
        "spring.cloud.discovery.client.simple.instances.service-voiture[0].uri=http://localhost:18082"
})
@ActiveProfiles("static")
class ThreeClientsTest {

    @TestConfiguration
    @RestController
    static class FakeCarApi {
        @GetMapping("/api/cars/byClient/{clientId}")
        CarDto car(@PathVariable Long clientId) {
            return new CarDto(10L, "Toyota", "Yaris", 2021, "12345-A-1", clientId);
        }
    }

    @Autowired
    private TestRestTemplate http;

    @ParameterizedTest
    @ValueSource(strings = {"rest", "feign", "webclient"})
    void eachClientReturnsTheCar(String method) {
        ResponseEntity<CarDto> response = http.getForEntity("/api/clients/1/car/" + method, CarDto.class);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody())
                .isEqualTo(new CarDto(10L, "Toyota", "Yaris", 2021, "12345-A-1", 1L));
    }
}
