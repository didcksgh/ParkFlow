package com.parkflow.api.controller;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;


@RestController
@RequestMapping("/admin/auth")
public class AdminAuthController {
    @GetMapping("/verify")
    public ResponseEntity<Void> verify() {
        return ResponseEntity.noContent().build();
    }
    
}
