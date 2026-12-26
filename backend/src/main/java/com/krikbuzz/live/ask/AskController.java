package com.krikbuzz.live.ask;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequestMapping("/api/matches/{id}/ask")
public class AskController {
 private final AskService service;public AskController(AskService service){this.service=service;}
 @PostMapping public AskService.Answer ask(@PathVariable String id,@Valid @RequestBody AskRequest request){
  if(!"demo".equals(id))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Match not found");
  return service.ask(id,request.question());
 }
 public record AskRequest(@NotBlank @Size(max=300) String question){}
}
