package com.example.ecommerce.controller;

import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.ProductImageStorage;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/*
 * ADMIN tải ảnh sản phẩm lên; trả về đường dẫn để điền vào imageUrl của sản phẩm.
 */
@RestController
@RequestMapping("/api/admin/uploads")
public class UploadController {

    private final AuthService authService;
    private final ProductImageStorage storage;

    public UploadController(AuthService authService, ProductImageStorage storage) {
        this.authService = authService;
        this.storage = storage;
    }

    @PostMapping("/product-image")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> uploadProductImage(
            @RequestParam(name = "file", required = false) MultipartFile file,
            @RequestHeader(name = "Authorization", required = false) String authorizationHeader
    ) {
        if (authService.authenticate(authorizationHeader).getRole() != UserRole.ADMIN)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý sản phẩm.");
        return Map.of("url", storage.store(file));
    }
}
