package com.krikbuzz.live.auth;
import jakarta.validation.constraints.*;
public final class AuthDtos {
    private AuthDtos() {}
    public record SignupRequest(@NotBlank @Email @Size(max=254) String email,
                                @NotBlank @Size(min=8,max=72) String password,
                                @NotBlank @Size(max=100) String name) {}
    public record LoginRequest(@NotBlank @Email @Size(max=254) String email,@NotBlank String password) {}
    public record UserView(Long id,String email,String name,String role) {}
    public record AuthResponse(String token,UserView user) {}
}
