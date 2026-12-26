package com.krikbuzz.live.config;
import org.springframework.boot.context.properties.ConfigurationProperties;
@ConfigurationProperties(prefix="app.simulator")
public class SimulatorProperties {
    private boolean enabled=true;
    public boolean isEnabled(){return enabled;} public void setEnabled(boolean v){enabled=v;}
}
