package com.examiq.planner;

import com.examiq.model.User;
import com.examiq.repository.UserRepository;
import com.examiq.service.AuthTokenService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:planner;MODE=MySQL;DB_CLOSE_DELAY=-1")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class PlannerApiTest {
    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;
    @Autowired private AuthTokenService auth;
    private final ObjectMapper json = new ObjectMapper();

    private String alice;
    private String bob;

    @BeforeEach
    void accounts() {
        alice = token();
        bob = token();
    }

    private String token() {
        User u = new User();
        u.setFullName("Test Student");
        u.setEmail(UUID.randomUUID() + "@test.local");
        u.setPassword("unused");
        u.setRole("STUDENT");
        return auth.generateToken(users.save(u));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String body) throws Exception {
        if (token != null) req.header("X-Auth-Token", token);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(req);
    }

    private long id(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private static String session(String start, String end) {
        return "{\"day\":2,\"subject\":\"Maths\",\"startTime\":\"" + start + "\",\"endTime\":\"" + end + "\"}";
    }

    @Test
    void sessionLifecycleOverlapAndIsolation() throws Exception {
        ResultActions made = call(post("/api/planner/timetable/sessions"), alice, session("09:00", "10:00"))
                .andExpect(status().isCreated());
        String url = "/api/planner/timetable/sessions/" + id(made);

        call(post("/api/planner/timetable/sessions"), alice, session("09:30", "10:30"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SESSION_OVERLAP"));
        call(post("/api/planner/timetable/sessions"), alice, session("10:00", "11:00")).andExpect(status().isCreated());
        call(post("/api/planner/timetable/sessions"), bob, session("09:00", "10:00")).andExpect(status().isCreated());

        call(get(url), bob, null).andExpect(status().isNotFound());
        call(put(url), bob, session("12:00", "13:00")).andExpect(status().isNotFound());
        call(delete(url), bob, null).andExpect(status().isNotFound());
        call(get(url), null, null).andExpect(status().isUnauthorized());

        call(put(url), alice, session("08:00", "09:00")).andExpect(status().isOk())
                .andExpect(jsonPath("$.startTime").value("08:00"));
        call(get("/api/planner/timetable?date=2026-12-16"), alice, null)
                .andExpect(jsonPath("$.sessions.length()").value(2));
        call(get("/api/planner/timetable?from=2026-12-14&to=2026-12-20"), alice, null)
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[2].sessions.length()").value(2));
        call(delete(url), alice, null).andExpect(status().isNoContent());
        call(get(url), alice, null).andExpect(status().isNotFound());
    }

    @Test
    void tasksKeepHistoryAndStayPrivate() throws Exception {
        ResultActions made = call(post("/api/planner/todos"), alice, "{\"date\":\"2026-12-15\",\"text\":\"Revise\"}")
                .andExpect(status().isCreated());
        String url = "/api/planner/todos/" + id(made);
        call(post("/api/planner/todos"), alice, "{\"date\":\"2026-12-16\",\"text\":\"Practice\"}");

        call(put(url), alice, "{\"text\":\"Revise optics\"}").andExpect(jsonPath("$.text").value("Revise optics"));
        call(patch(url + "/completion"), alice, "{\"done\":true}").andExpect(jsonPath("$.done").value(true));
        call(patch(url + "/completion"), alice, "{\"done\":false}").andExpect(jsonPath("$.done").value(false));
        call(put("/api/planner/todo-days/2026-12-15"), alice, "{\"notes\":\"n\",\"priorities\":[\"a\"]}")
                .andExpect(status().isOk());

        call(get("/api/planner/todos?date=2026-12-15"), alice, null)
                .andExpect(jsonPath("$.tasks.length()").value(1)).andExpect(jsonPath("$.notes").value("n"));
        call(get("/api/planner/todos?from=2026-12-01&to=2026-12-31"), alice, null)
                .andExpect(jsonPath("$.days['2026-12-16'].tasks.length()").value(1));
        call(get("/api/planner/todos?date=2026-12-15"), bob, null)
                .andExpect(jsonPath("$.tasks.length()").value(0)).andExpect(jsonPath("$.notes").value(""));
        call(patch(url + "/completion"), bob, "{\"done\":true}").andExpect(status().isNotFound());
        call(delete(url), bob, null).andExpect(status().isNotFound());
        call(delete(url), alice, null).andExpect(status().isNoContent());
    }

    @Test
    void themesPersistPerStudent() throws Exception {
        call(patch("/api/planner/preferences"), alice, "{\"timetableTheme\":\"sage\"}").andExpect(status().isOk());
        call(get("/api/planner/preferences"), alice, null)
                .andExpect(jsonPath("$.timetableTheme").value("sage")).andExpect(jsonPath("$.todoTheme").value("rose"));
        call(get("/api/planner/preferences"), bob, null).andExpect(jsonPath("$.timetableTheme").value("ocean"));
        call(patch("/api/planner/preferences"), alice, "{\"timetableTheme\":\"neon\"}").andExpect(status().isBadRequest());
    }
}
