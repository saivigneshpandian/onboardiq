package com.onboardiq.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardiq.repository.EmailLogRepository;
import com.onboardiq.repository.EmailTemplateRepository;
import com.onboardiq.repository.UserRepository;
import com.onboardiq.service.EmailSender;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserControllerTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository userRepository;
    @Autowired EmailLogRepository logRepository;
    @Autowired Clock clock;

    @MockitoBean EmailSender emailSender;

    @Autowired EmailTemplateRepository templateRepository;

    @BeforeEach
    void clean() {
        logRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
        // keep only the five seeded templates, so tests sharing this H2 database see the same sequence
        templateRepository.findAll().stream()
                .filter(t -> t.getDayNumber() > 5)
                .forEach(templateRepository::delete);
    }

    private String userJson(String email) {
        return """
                { "name": "Asha Rao", "email": "%s", "role": "Product Manager", "signupDate": "%s" }
                """.formatted(email, LocalDate.now(clock).minusDays(1));
    }

    @Test
    void createReturns201WithCurrentDay() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(userJson("asha@example.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("asha@example.com"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.currentDay").value(2));
    }

    @Test
    void t11_invalidEmailReturns400WithErrorShape() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(userJson("not-an-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Email format is invalid"))
                .andExpect(jsonPath("$.path").value("/api/users"));
    }

    @Test
    void t12_existingEmailReturns409() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(userJson("asha@example.com")))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(userJson("ASHA@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Email already exists"))
                .andExpect(jsonPath("$.path").value("/api/users"))
                .andExpect(jsonPath("$.timestamp", containsString("+05:30")));
    }

    @Test
    void missingFieldsReturn400() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Name is required")));
    }

    @Test
    void pauseFilterGetAndDelete() throws Exception {
        String body = mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
                        .content(userJson("asha@example.com")))
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(body).get("id").asLong();

        mvc.perform(patch("/api/users/" + id + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PAUSED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"));

        mvc.perform(get("/api/users").param("status", "PAUSED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/users").param("status", "ACTIVE"))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/users").param("status", "NOPE"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/users/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("asha@example.com"))
                .andExpect(jsonPath("$.history", hasSize(0)));

        mvc.perform(delete("/api/users/" + id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/users/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void jobEndpointStatsAndLogs() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(userJson("asha@example.com")))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/jobs/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(1))
                .andExpect(jsonPath("$.skippedAlreadySent").value(0));
        mvc.perform(post("/api/jobs/run"))
                .andExpect(jsonPath("$.sent").value(0))
                .andExpect(jsonPath("$.skippedAlreadySent").value(1));

        mvc.perform(get("/api/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usersByStatus.ACTIVE").value(1))
                .andExpect(jsonPath("$.sentToday").value(1))
                .andExpect(jsonPath("$.failedToday").value(0));

        mvc.perform(get("/api/logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].dayNumber").value(2))
                .andExpect(jsonPath("$[0].status").value("SENT"))
                .andExpect(jsonPath("$[0].userEmail").value("asha@example.com"));
        mvc.perform(get("/api/logs").param("status", "FAILED"))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void templatesListCreateUpdateAndConflict() throws Exception {
        mvc.perform(get("/api/templates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dayNumber").value(1));

        String created = mvc.perform(post("/api/templates").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":6,\"subject\":\"Day {{day}}\",\"body\":\"Hi {{name}}\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(created);

        mvc.perform(post("/api/templates").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":6,\"subject\":\"Again\",\"body\":\"x\"}"))
                .andExpect(status().isConflict());

        mvc.perform(put("/api/templates/" + node.get("id").asLong()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":6,\"subject\":\"Bonus day\",\"body\":\"Hi {{name}}\",\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("Bonus day"))
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(post("/api/templates").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":0,\"subject\":\"\",\"body\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }
}
