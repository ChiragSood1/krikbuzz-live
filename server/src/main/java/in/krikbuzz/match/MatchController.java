package in.krikbuzz.match;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/matches")
class MatchController {
    private final MatchStore store;
    private final MatchSimulator simulator;
    private final JsonMapper json;

    MatchController(MatchStore store, MatchSimulator simulator, JsonMapper json) {
        this.store = store;
        this.simulator = simulator;
        this.json = json;
    }

    @GetMapping
    List<MatchSnapshot> matches() {
        return List.of(store.snapshot(MatchSimulator.DEMO));
    }

    @GetMapping("/{id}")
    MatchSnapshot snapshot(@PathVariable String id) {
        return store.snapshot(id);
    }

    @PostMapping("/{id}/simulate")
    Delivery simulate(@PathVariable String id) {
        return simulator.advance(id);
    }

    @GetMapping(value = "/{id}/balls", produces = MediaType.APPLICATION_JSON_VALUE)
    void balls(@PathVariable String id, @RequestParam(defaultValue = "0") long since,
               HttpServletResponse response) throws IOException {
        if (since < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Negative cursor");
        long through = store.cursor(id);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        var output = response.getOutputStream();
        // Finish the JSON document only after the entire captured interval was written.
        output.print("{\"balls\":[");
        long cursor = since;
        while (cursor < through) {
            List<Delivery> page = store.page(id, cursor, through);
            if (page.isEmpty()) throw new IllegalStateException("Incomplete stream");
            for (Delivery ball : page) {
                if (ball.seq() != cursor + 1) throw new IllegalStateException("Noncontiguous stream");
                if (cursor != since) output.print(",");
                output.write(json.writeValueAsBytes(ball));
                cursor = ball.seq();
            }
        }
        output.print("]}");
    }
}
