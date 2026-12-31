package com.example.ecommerce.controller;

import com.example.ecommerce.dto.ChangeUserActiveRequest;
import com.example.ecommerce.dto.UserPageResponse;
import com.example.ecommerce.service.UserManagementService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/users")
public class UserManagementController {
    private final UserManagementService management;

    public UserManagementController(UserManagementService management) {
        this.management = management;
    }

    @GetMapping
    public UserPageResponse list(@RequestHeader(name = "Authorization", required = false) String header,
            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "") String role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return management.list(header, q, role, active, page, size);
    }

    @PatchMapping("/{id}/active")
    public UserPageResponse.Summary changeActive(@PathVariable Long id, @Valid @RequestBody ChangeUserActiveRequest request,
            @RequestHeader(name = "Authorization", required = false) String header) {
        return management.changeActive(id, request, header);
    }
}
