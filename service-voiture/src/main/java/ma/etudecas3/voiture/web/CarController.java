package ma.etudecas3.voiture.web;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import ma.etudecas3.voiture.model.Car;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cars")
public class CarController {

    // 内存数据：不使用数据库，避免 MySQL 影响延迟测量
    private final Map<Long, Car> carsByClient = new ConcurrentHashMap<>();

    private final long delayMs;

    public CarController(@Value("${car.delay-ms:20}") long delayMs) {
        this.delayMs = delayMs;
        List.of(
                new Car(10L, "Toyota", "Yaris", 2021, "12345-A-1", 1L),
                new Car(11L, "Dacia", "Logan", 2019, "23456-B-6", 2L),
                new Car(12L, "Renault", "Clio", 2022, "34567-D-6", 3L),
                new Car(13L, "Peugeot", "208", 2020, "45678-H-1", 4L),
                new Car(14L, "Hyundai", "Tucson", 2023, "56789-A-26", 5L)
        ).forEach(car -> carsByClient.put(car.clientId(), car));
    }

    @GetMapping("/byClient/{clientId}")
    public ResponseEntity<Car> byClient(@PathVariable Long clientId) throws InterruptedException {
        // 人为延迟（默认 20 毫秒），让三种 HTTP 客户端之间的差异更明显
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }
        Car car = carsByClient.get(clientId);
        return car == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(car);
    }

    @GetMapping
    public List<Car> all() {
        return List.copyOf(carsByClient.values());
    }
}
