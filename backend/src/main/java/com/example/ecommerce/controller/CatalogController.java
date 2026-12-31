package com.example.ecommerce.controller;

import com.example.ecommerce.dto.CatalogRequest;
import com.example.ecommerce.entity.CatalogEntry;
import com.example.ecommerce.service.CatalogService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api")
public class CatalogController {
    private final CatalogService service;
    public CatalogController(CatalogService service) { this.service = service; }
    @GetMapping("/{resource:categories|brands}")
    public List<CatalogEntry> list(@PathVariable String resource,
            @RequestParam(defaultValue = "false") boolean all,
            @RequestHeader(name = "Authorization", required = false) String header) {
        return service.list(CatalogService.kind(resource), all, header);
    }
    @PostMapping("/{resource:categories|brands}")
    public ResponseEntity<CatalogEntry> create(@PathVariable String resource, @Valid @RequestBody CatalogRequest request,
            @RequestHeader(name = "Authorization", required = false) String header) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.save(CatalogService.kind(resource), null, request, header));
    }
    @PutMapping("/{resource:categories|brands}/{id}")
    public CatalogEntry update(@PathVariable String resource, @PathVariable Long id, @Valid @RequestBody CatalogRequest request,
            @RequestHeader(name = "Authorization", required = false) String header) {
        return service.save(CatalogService.kind(resource), id, request, header);
    }
    @DeleteMapping("/{resource:categories|brands}/{id}")
    public ResponseEntity<CatalogEntry> archive(@PathVariable String resource, @PathVariable Long id,
            @RequestHeader(name = "Authorization", required = false) String header) {
        return ResponseEntity.ok(service.archive(CatalogService.kind(resource), id, header));
    }
}
