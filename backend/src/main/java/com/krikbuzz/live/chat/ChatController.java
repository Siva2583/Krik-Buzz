package com.krikbuzz.live.chat;
import jakarta.validation.constraints.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController @RequestMapping("/api/matches/{id}/chat")
public class ChatController {
 private final ChatService service;
 public ChatController(ChatService service){this.service=service;}
 @PostMapping public ChatService.ChatView send(@PathVariable String id,@RequestBody(required=false) ChatRequest body,Authentication auth){validate(id);return service.send(auth.getName(),id,body==null?null:body.text());}
 @GetMapping public Map<String,Object> recent(@PathVariable String id){validate(id);return Map.of("messages",service.recent(id));}
 private void validate(String id){if(!"demo".equals(id))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Match not found");}
 public record ChatRequest(String text){}
}
