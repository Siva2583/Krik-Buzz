package com.krikbuzz.live.config;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<?> validation(MethodArgumentNotValidException ex){
        String message=ex.getBindingResult().getFieldErrors().stream().findFirst().map(e->e.getField()+": "+e.getDefaultMessage()).orElse("Invalid request");
        return error(HttpStatus.BAD_REQUEST,message);
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, ConstraintViolationException.class})
    ResponseEntity<?> malformed(Exception ex){return error(HttpStatus.BAD_REQUEST,"Malformed or invalid request");}
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> status(ResponseStatusException ex){return error(HttpStatus.valueOf(ex.getStatusCode().value()),ex.getReason()==null?"Request failed":ex.getReason());}
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<?> integrity(DataIntegrityViolationException ex){return error(HttpStatus.CONFLICT,"Request conflicts with existing data");}
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception ex){return error(HttpStatus.INTERNAL_SERVER_ERROR,"An unexpected error occurred");}
    private ResponseEntity<?> error(HttpStatus status,String message){return ResponseEntity.status(status).body(Map.of("status",status.value(),"error",status.getReasonPhrase(),"message",message));}
}
