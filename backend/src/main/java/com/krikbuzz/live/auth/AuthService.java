package com.krikbuzz.live.auth;
import com.krikbuzz.live.security.JwtService;
import com.krikbuzz.live.user.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    private final UserRepository users; private final PasswordEncoder encoder; private final JwtService jwt;
    public AuthService(UserRepository users,PasswordEncoder encoder,JwtService jwt){this.users=users;this.encoder=encoder;this.jwt=jwt;}
    @Transactional
    public AuthDtos.AuthResponse signup(AuthDtos.SignupRequest req) {
        String email=req.email().trim().toLowerCase();
        if(users.existsByEmailIgnoreCase(email)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Email is already registered");
        AppUser user;
        try { user=users.saveAndFlush(new AppUser(email,encoder.encode(req.password()),req.name().trim(),Role.FAN)); }
        catch(DataIntegrityViolationException ex){throw new ResponseStatusException(HttpStatus.CONFLICT,"Email is already registered");}
        return response(user);
    }
    @Transactional(readOnly=true)
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest req) {
        AppUser user=users.findByEmailIgnoreCase(req.email().trim()).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password"));
        if(!encoder.matches(req.password(),user.getPasswordHash())) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password");
        return response(user);
    }
    private AuthDtos.AuthResponse response(AppUser u){return new AuthDtos.AuthResponse(jwt.createToken(u),new AuthDtos.UserView(u.getId(),u.getEmail(),u.getName(),u.getRole().name()));}
}
