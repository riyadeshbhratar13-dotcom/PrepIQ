package com.examiq.planner;

import com.examiq.planner.PlannerDtos.*;
import com.examiq.service.AuthTokenService;
import com.examiq.student.BadInput;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Map;

/** Study Planner APIs. The student always comes from the X-Auth-Token header. */
@RestController
@RequestMapping("/api/planner")
@CrossOrigin(origins = "*")
public class PlannerController {
    private static final String TOKEN = "X-Auth-Token";

    @Autowired
    private AuthTokenService auth;
    @Autowired
    private PlannerService planner;

    private Long me(String token) {
        return auth.authenticateToken(null, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again"))
                .getId();
    }

    @GetMapping("/timetable")
    public Object timetable(@RequestHeader(value = TOKEN, required = false) String token,
                            @RequestParam(value = "date", required = false) String date,
                            @RequestParam(value = "from", required = false) String from,
                            @RequestParam(value = "to", required = false) String to) {
        Long user = me(token);
        if (date != null) {
            LocalDate d = PlannerRules.date(date);
            return planner.dated(user, d, d).get(0);
        }
        if (from != null || to != null) {
            return Map.of("days", planner.dated(user, PlannerRules.date(from), PlannerRules.date(to)));
        }
        return Map.of("sessions", planner.week(user));
    }

    @PostMapping("/timetable/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionDto createSession(@RequestHeader(value = TOKEN, required = false) String token,
                                    @RequestBody Map<String, Object> body) {
        return planner.saveSession(me(token), null, body);
    }

    @GetMapping("/timetable/sessions/{id}")
    public SessionDto session(@RequestHeader(value = TOKEN, required = false) String token, @PathVariable("id") Long id) {
        return planner.session(me(token), id);
    }

    @PutMapping("/timetable/sessions/{id}")
    public SessionDto updateSession(@RequestHeader(value = TOKEN, required = false) String token,
                                    @PathVariable("id") Long id, @RequestBody Map<String, Object> body) {
        return planner.saveSession(me(token), id, body);
    }

    @DeleteMapping("/timetable/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSession(@RequestHeader(value = TOKEN, required = false) String token, @PathVariable("id") Long id) {
        planner.deleteSession(me(token), id);
    }

    @GetMapping("/todos")
    public Object todos(@RequestHeader(value = TOKEN, required = false) String token,
                        @RequestParam(value = "date", required = false) String date,
                        @RequestParam(value = "from", required = false) String from,
                        @RequestParam(value = "to", required = false) String to) {
        Long user = me(token);
        if (date != null) return planner.day(user, PlannerRules.date(date));
        if (from != null || to != null) {
            return Map.of("days", planner.history(user, PlannerRules.date(from), PlannerRules.date(to)));
        }
        throw new BadInput("Send date, or from and to");
    }

    @PostMapping("/todos")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskDto createTask(@RequestHeader(value = TOKEN, required = false) String token,
                              @RequestBody Map<String, Object> body) {
        return planner.createTask(me(token), body);
    }

    @GetMapping("/todos/{id}")
    public TaskDto task(@RequestHeader(value = TOKEN, required = false) String token, @PathVariable("id") Long id) {
        return planner.task(me(token), id);
    }

    @PutMapping("/todos/{id}")
    public TaskDto updateTask(@RequestHeader(value = TOKEN, required = false) String token,
                              @PathVariable("id") Long id, @RequestBody Map<String, Object> body) {
        return planner.updateTask(me(token), id, body);
    }

    @PatchMapping("/todos/{id}/completion")
    public TaskDto completion(@RequestHeader(value = TOKEN, required = false) String token,
                              @PathVariable("id") Long id, @RequestBody Map<String, Object> body) {
        return planner.setDone(me(token), id, body);
    }

    @DeleteMapping("/todos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTask(@RequestHeader(value = TOKEN, required = false) String token, @PathVariable("id") Long id) {
        planner.deleteTask(me(token), id);
    }

    @PutMapping("/todo-days/{date}")
    public DayDto saveDay(@RequestHeader(value = TOKEN, required = false) String token,
                          @PathVariable("date") String date, @RequestBody Map<String, Object> body) {
        return planner.saveDay(me(token), PlannerRules.date(date), body);
    }

    @GetMapping("/preferences")
    public PreferenceDto preferences(@RequestHeader(value = TOKEN, required = false) String token) {
        return planner.preferences(me(token));
    }

    @PatchMapping("/preferences")
    public PreferenceDto savePreferences(@RequestHeader(value = TOKEN, required = false) String token,
                                         @RequestBody Map<String, Object> body) {
        return planner.savePreferences(me(token), body);
    }
}
