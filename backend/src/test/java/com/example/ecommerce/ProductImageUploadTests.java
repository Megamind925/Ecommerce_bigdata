package com.example.ecommerce;

import com.example.ecommerce.controller.ProductExceptionHandler;
import com.example.ecommerce.controller.UploadController;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.ProductImageStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProductImageUploadTests {
    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0x0D};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};

    @TempDir Path root;
    private ProductImageStorage storage;
    private MockMvc mvc;

    @BeforeEach void setup() {
        storage = new ProductImageStorage(root.toString());
        AuthService auth = mock(AuthService.class);
        when(auth.authenticate("Bearer admin")).thenReturn(user(UserRole.ADMIN));
        when(auth.authenticate("Bearer customer")).thenReturn(user(UserRole.CUSTOMER));
        when(auth.authenticate(null)).thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu token đăng nhập"));
        mvc = MockMvcBuilders.standaloneSetup(new UploadController(auth, storage))
                .setControllerAdvice(new ProductExceptionHandler()).build();
    }

    @Test void storesImagesUnderRandomNamesWithDetectedExtension() throws Exception {
        String jpg = storage.store(file("photo.png", JPG));
        String png = storage.store(file("photo.jpg", PNG));
        String webp = storage.store(file("x", WEBP));

        assertTrue(jpg.matches("/uploads/products/[0-9a-f-]{36}\\.jpg"), jpg);
        assertTrue(png.endsWith(".png"));
        assertTrue(webp.endsWith(".webp"));
        Path saved = root.resolve("products").resolve(jpg.substring(jpg.lastIndexOf('/') + 1));
        assertArrayEquals(JPG, Files.readAllBytes(saved));
        try (var files = Files.list(root.resolve("products"))) {
            assertEquals(3, files.count(), "không để lại file tạm");
        }
    }

    @Test void rejectsNonImagesEvenWithImageNameAndType() {
        var error = assertThrows(ResponseStatusException.class,
                () -> storage.store(new MockMultipartFile("file", "evil.jpg", "image/jpeg", "<svg onload=alert(1)>".getBytes())));
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, error.getStatusCode());
        assertFalse(Files.exists(root.resolve("products")) && root.resolve("products").toFile().list().length > 0);
    }

    @Test void rejectsEmptyAndOversizedFiles() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> storage.store(file("empty.jpg", new byte[0]))).getStatusCode());
        byte[] big = new byte[(int) ProductImageStorage.MAX_BYTES + 1];
        System.arraycopy(JPG, 0, big, 0, JPG.length);
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, assertThrows(ResponseStatusException.class,
                () -> storage.store(file("big.jpg", big))).getStatusCode());
    }

    @Test void adminUploadReturnsUrl() throws Exception {
        mvc.perform(multipart("/api/admin/uploads/product-image").file(file("a.jpg", JPG)).header("Authorization", "Bearer admin"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.matchesPattern("/uploads/products/.+\\.jpg")));
    }

    @Test void onlyAdminsMayUpload() throws Exception {
        mvc.perform(multipart("/api/admin/uploads/product-image").file(file("a.jpg", JPG)).header("Authorization", "Bearer customer"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Bạn không có quyền quản lý sản phẩm."));
        mvc.perform(multipart("/api/admin/uploads/product-image").file(file("a.jpg", JPG)))
                .andExpect(status().isUnauthorized());
        assertFalse(Files.exists(root.resolve("products")));
    }

    @Test void invalidUploadReturnsProblemDetail() throws Exception {
        mvc.perform(multipart("/api/admin/uploads/product-image").file(file("a.gif", "GIF89a....".getBytes())).header("Authorization", "Bearer admin"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail").value("Chỉ nhận ảnh JPG, PNG hoặc WEBP."));
        mvc.perform(multipart("/api/admin/uploads/product-image").header("Authorization", "Bearer admin"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Vui lòng chọn một file ảnh."));
    }

    private static MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("file", name, "application/octet-stream", content);
    }

    private static User user(UserRole role) {
        User user = new User();
        user.setRole(role);
        user.setActive(true);
        return user;
    }
}
