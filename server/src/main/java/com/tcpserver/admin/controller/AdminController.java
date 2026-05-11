package com.websocket.admin.controller;

import com.websocket.admin.service.AdminService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * REST endpoints for administrative tasks.
 */
@RestController
@RequestMapping("/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @PostMapping("/kick/{clientId}")
    public ResponseEntity<Map<String, String>> kickClient(@PathVariable int clientId) {
        adminService.kickAndRevoke(clientId);
        return ResponseEntity.ok(Map.of("status", "ok", "message", "Client " + clientId + " kicked and revoked"));
    }

    @PostMapping("/broadcast")
    public ResponseEntity<Map<String, String>> broadcast(@RequestBody Map<String, String> body) {
        String msg = body.getOrDefault("message", "System Maintenance");
        adminService.broadcastMaintenance(msg);
        return ResponseEntity.ok(Map.of("status", "ok", "message", "Broadcast sent"));
    }
}
