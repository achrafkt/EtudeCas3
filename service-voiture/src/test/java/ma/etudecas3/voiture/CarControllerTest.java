package ma.etudecas3.voiture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "car.delay-ms=0")
@AutoConfigureMockMvc
@ActiveProfiles("static")
class CarControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void returnsCarOfClient() throws Exception {
        mvc.perform(get("/api/cars/byClient/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.marque").value("Toyota"))
                .andExpect(jsonPath("$.modele").value("Yaris"))
                .andExpect(jsonPath("$.clientId").value(1));
    }

    @Test
    void unknownClientGives404() throws Exception {
        mvc.perform(get("/api/cars/byClient/999")).andExpect(status().isNotFound());
    }
}
