package com.websocket;
import io.github.cdimascio.dotenv.Dotenv;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;
@EnableScheduling
@SpringBootApplication(scanBasePackages = {"com.websocket"})
public class WsServerApplication {
    public static void main(String[] args) {
        try {
            Dotenv dotenv = Dotenv.configure().ignoreIfMissing().load();
            dotenv.entries().forEach(entry -> System.setProperty(entry.getKey(), entry.getValue()));
        } catch (Exception e) {
        }
        boolean hasDisplay = false;
        try {
            String display = System.getenv("DISPLAY");
            String wayland = System.getenv("WAYLAND_DISPLAY");
            String os = System.getProperty("os.name", "").toLowerCase();
            boolean isUnixLike = os.contains("nix") || os.contains("nux");  
            if (!isUnixLike || display != null || wayland != null) {
                hasDisplay = true;
            }
        } catch (Exception ignored) {
        }
        new SpringApplicationBuilder(WsServerApplication.class)
            .headless(!hasDisplay) 
            .run(args);
    }
}
