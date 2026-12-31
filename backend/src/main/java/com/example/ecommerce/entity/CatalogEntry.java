package com.example.ecommerce.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "catalog_entries", uniqueConstraints = @UniqueConstraint(columnNames = {"kind", "normalized_name"}))
public class CatalogEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 16)
    private String kind;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(name = "normalized_name", nullable = false, length = 120)
    private String normalizedName;
    @Column(length = 24)
    private String icon;
    @Column(nullable = false)
    private boolean active = true;
    @Version
    private Long version;

    public Long getId() { return id; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getNormalizedName() { return normalizedName; }
    public void setNormalizedName(String name) { this.normalizedName = name; }
    public String getIcon() { return icon; }
    public void setIcon(String icon) { this.icon = icon; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Long getVersion() { return version; }
}
