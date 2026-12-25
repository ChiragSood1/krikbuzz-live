package in.krikbuzz.prediction;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/matches/{id}/predictions")
class PredictionController {
    private final PredictionService service;

    PredictionController(PredictionService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PredictionService.Accepted predict(@PathVariable String id, @AuthenticationPrincipal Jwt jwt,
                                       @RequestParam(required = false) Long gameId, @RequestBody JsonNode body) {
        // Reject coercions such as a fractional over, numeric string or Boolean.
        if (body.size() != 3 || !body.path("innings").isInt() || !body.path("over").isInt()
                || !body.path("bucket").isString()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return service.submit(id, UUID.fromString(jwt.getSubject()), gameId,
                body.get("innings").asInt(), body.get("over").asInt(), body.get("bucket").asString());
    }
}
