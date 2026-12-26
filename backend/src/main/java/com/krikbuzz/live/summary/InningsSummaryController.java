package com.krikbuzz.live.summary;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.Map;

@RestController
@RequestMapping("/api/matches/{id}/summaries")
public class InningsSummaryController {
    private final InningsSummaryService summaries;

    public InningsSummaryController(InningsSummaryService summaries) {
        this.summaries = summaries;
    }

    @GetMapping
    public Map<String, Object> latest(@PathVariable String id) {
        if (!"demo".equals(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found");
        return Map.of("summaries", summaries.latest(id));
    }
}
