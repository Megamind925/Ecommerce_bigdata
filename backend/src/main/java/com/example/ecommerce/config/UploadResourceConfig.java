package com.example.ecommerce.config;

import com.example.ecommerce.service.ProductImageStorage;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

/*
 * Phục vụ ảnh đã tải lên tại /uploads/products/<uuid>.<ext>.
 * Tên file là UUID và không bao giờ bị ghi đè nên trình duyệt được cache lâu.
 */
@Configuration
public class UploadResourceConfig implements WebMvcConfigurer {

    private final ProductImageStorage storage;

    public UploadResourceConfig(ProductImageStorage storage) {
        this.storage = storage;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = storage.directory().toUri().toString();
        registry.addResourceHandler(ProductImageStorage.URL_PREFIX + "**")
                .addResourceLocations(location.endsWith("/") ? location : location + "/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    }
}
