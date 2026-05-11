package com.websocket.config;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
@Configuration
@ConfigurationProperties(prefix = "ws.server")
public class WsProperties {
    private int port = 9090;
    private int queueCapacity = 100;
    private String outputDir = "received_images";
    private int shutdownDrainTimeoutSeconds = 600;
    private boolean fsyncOnWrite = false;
    private String dataDir = "data";
    private String jwtSecret = "change-me-to-a-256-bit-secret-key-in-production";
    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }
    public int getQueueCapacity() { return queueCapacity; }
    public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
    public String getOutputDir() { return outputDir; }
    public void setOutputDir(String outputDir) { this.outputDir = outputDir; }
    public int getShutdownDrainTimeoutSeconds() { return shutdownDrainTimeoutSeconds; }
    public void setShutdownDrainTimeoutSeconds(int shutdownDrainTimeoutSeconds) { this.shutdownDrainTimeoutSeconds = shutdownDrainTimeoutSeconds; }
    public boolean isFsyncOnWrite() { return fsyncOnWrite; }
    public void setFsyncOnWrite(boolean fsyncOnWrite) { this.fsyncOnWrite = fsyncOnWrite; }
    public String getDataDir() { return dataDir; }
    public void setDataDir(String dataDir) { this.dataDir = dataDir; }
    public String getJwtSecret() { return jwtSecret; }
    public void setJwtSecret(String jwtSecret) { this.jwtSecret = jwtSecret; }
}
