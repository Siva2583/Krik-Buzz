package com.krikbuzz.live.match;
import com.krikbuzz.live.ball.*;
import com.krikbuzz.live.sim.SimulatorService;
import com.krikbuzz.live.score.ScoreboardService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController @Validated @RequestMapping("/api/matches")
public class MatchController {
    private final BallRepository balls; private final SimulatorService simulator; private final ScoreboardService scoreboard;
    public MatchController(BallRepository balls,SimulatorService simulator,ScoreboardService scoreboard){this.balls=balls;this.simulator=simulator;this.scoreboard=scoreboard;}
    @GetMapping public Map<String,Object> list(){return Map.of("matches",List.of(Map.of("id","demo","name","India vs Australia","status","LIVE","cycle",1,"innings",1)));}
    @GetMapping("/{id}") public Map<String,Object> detail(@PathVariable String id){validateId(id);return Map.of("id",id,"name","India vs Australia","status","LIVE","score",scoreboard.score(id));}
    @GetMapping("/{id}/balls") public Map<String,List<Ball>> balls(@PathVariable String id,@RequestParam(defaultValue="0") @Min(0) long since){
        validateId(id);return Map.of("balls",balls.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(id,since));
    }
    @PostMapping("/{id}/simulate") public Map<String,Object> simulate(@PathVariable String id,@Valid @RequestBody(required=false) SimulateRequest req){
        validateId(id);int count=req==null?1:req.count();return Map.of("matchId",id,"created",simulator.generateNow(id,count));
    }
    private void validateId(String id){if(!"demo".equals(id)) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Match not found");}
    public record SimulateRequest(@Min(1) @Max(20) int count) {}
}
