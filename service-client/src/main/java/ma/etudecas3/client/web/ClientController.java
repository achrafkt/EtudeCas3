package ma.etudecas3.client.web;

import ma.etudecas3.client.model.CarDto;
import ma.etudecas3.client.service.CarService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Un endpoint par technique : même service appelé, même payload,
 * même discovery -> comparaison à conditions identiques (A2.2).
 */
@RestController
@RequestMapping("/api/clients")
public class ClientController {

    private final CarService carService;

    public ClientController(CarService carService) {
        this.carService = carService;
    }

    @GetMapping("/{id}/car/rest")
    public CarDto viaRestTemplate(@PathVariable Long id) {
        return carService.viaRestTemplate(id);
    }

    @GetMapping("/{id}/car/feign")
    public CarDto viaFeign(@PathVariable Long id) {
        return carService.viaFeign(id);
    }

    @GetMapping("/{id}/car/webclient")
    public CarDto viaWebClient(@PathVariable Long id) {
        return carService.viaWebClient(id);
    }
}
