package com.krikbuzz.live.config;
import org.springframework.boot.context.properties.ConfigurationProperties;
@ConfigurationProperties(prefix="app.admin")
public class AdminProperties {
    private String email="", password="", name="Krikbuzz Admin";
    public String getEmail(){return email;} public void setEmail(String v){email=v;}
    public String getPassword(){return password;} public void setPassword(String v){password=v;}
    public String getName(){return name;} public void setName(String v){name=v;}
}
