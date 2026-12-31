package com.example.ecommerce.service;

import com.example.ecommerce.dto.*;
import com.example.ecommerce.entity.CatalogEntry;
import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@Service
public class CatalogService {
    private final CatalogEntryRepository entries;
    private final ProductRepository products;
    private final AuthService auth;
    public CatalogService(CatalogEntryRepository entries, ProductRepository products, AuthService auth) {
        this.entries = entries; this.products = products; this.auth = auth;
    }
    public static String kind(String resource) {
        return switch (resource) {
            case "categories" -> "CATEGORY";
            case "brands" -> "BRAND";
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục quản lý");
        };
    }
    @Transactional(readOnly = true)
    public List<CatalogEntry> list(String kind, boolean all, String header) {
        if (all) requireAdmin(header);
        return all ? entries.findByKindOrderByNameAsc(kind) : entries.findByKindAndActiveTrueOrderByNameAsc(kind);
    }
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public CatalogEntry save(String kind, Long id, CatalogRequest request, String header) {
        requireAdmin(header);
        CatalogEntry entry = id == null ? new CatalogEntry() : getLocked(id, kind);
        if (id != null && !Objects.equals(request.expectedVersion(), entry.getVersion()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Dữ liệu đã thay đổi. Vui lòng tải lại trước khi sửa.");
        String name = request.name().trim().replaceAll("\\s+", " ");
        String normalized = name.toLowerCase(Locale.ROOT);
        if (entries.existsByKindAndNormalizedNameAndIdNot(kind, normalized, id == null ? -1L : id))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tên này đã được sử dụng");
        if (!request.active()) ensureUnused(kind, id);
        entry.setKind(kind); entry.setName(name); entry.setNormalizedName(normalized);
        entry.setIcon("CATEGORY".equals(kind) ? (request.icon() == null ? "grid" : request.icon()) : "box");
        entry.setActive(request.active());
        CatalogEntry saved = entries.saveAndFlush(entry);
        if (id != null && "BRAND".equals(kind)) products.renameBrand(id, name);
        return saved;
    }
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public CatalogEntry archive(String kind, Long id, String header) {
        requireAdmin(header);
        CatalogEntry entry = getLocked(id, kind);
        ensureUnused(kind, id);
        entry.setActive(false);
        return entries.saveAndFlush(entry);
    }
    private void ensureUnused(String kind, Long id) {
        if (id == null) return;
        long used = "CATEGORY".equals(kind) ? products.countByCategoryIdAndActiveTrue(id) : products.countByBrandIdAndActiveTrue(id);
        if (used > 0) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Đang có sản phẩm sử dụng mục này. Hãy chuyển sản phẩm sang mục khác trước.");
    }
    private CatalogEntry getLocked(Long id, String kind) {
        return entries.findForUpdate(id).filter(entry -> kind.equals(entry.getKind()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy dữ liệu"));
    }
    @Transactional
    public ProductCatalogSelection resolveSelection(ProductRequest request) {
        CatalogEntry category = request.categoryId() == null ? null : getLocked(request.categoryId(), "CATEGORY");
        if (category != null && !category.isActive())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh mục đã ngừng sử dụng");
        CatalogEntry brand = null;
        if (request.brandId() != null) brand = getLocked(request.brandId(), "BRAND");
        else if (request.brand() != null && !request.brand().isBlank())
            brand = entries.findBrandForUpdate(request.brand().trim().toLowerCase(Locale.ROOT))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hãy tạo hãng trước khi thêm sản phẩm"));
        if (brand != null && !brand.isActive())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hãng đã ngừng sử dụng");
        return new ProductCatalogSelection(category == null ? null : category.getId(),
                brand == null ? null : brand.getId(), brand == null ? null : brand.getName());
    }
    private void requireAdmin(String header) {
        if (auth.authenticate(header).getRole() != UserRole.ADMIN)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý danh mục và hãng");
    }
}
