package com.krikbuzz.live.prediction;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequestMapping("/api/matches/{id}")
public class PredictionController {
 private final PredictionService service;
 public PredictionController(PredictionService service){this.service=service;}
 @PostMapping("/predictions") public PredictionService.PredictionView submit(@PathVariable String id,@Valid @RequestBody PredictionRequest request,Authentication auth){
  validate(id);return service.submit(auth.getName(),id,request.innings(),request.over(),request.bucket());
 }
 @GetMapping("/leaderboard") public Map<String,Object> leaderboard(@PathVariable String id){validate(id);return service.leaderboard(id);}
 private void validate(String id){if(!"demo".equals(id))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Match not found");}
 public record PredictionRequest(@NotNull @Min(1) @Max(2) Integer innings,@NotNull @Min(0) @Max(19) Integer over,@NotBlank String bucket){}
}
