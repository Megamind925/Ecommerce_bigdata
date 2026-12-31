package com.example.ecommerce.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "app.catalog.initialize", havingValue = "true", matchIfMissing = true)
public class CatalogInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    public CatalogInitializer(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override @Transactional
    public void run(ApplicationArguments arguments) {
        String[] names = {"Điện thoại", "Laptop", "Tivi", "Máy giặt", "Tủ lạnh"};
        String[] icons = {"phone", "laptop", "tv", "washer", "fridge"};
        for (int i = 0; i < names.length; i++) jdbc.update("""
                INSERT INTO catalog_entries (id,kind,name,normalized_name,icon,active,version)
                VALUES (?,'CATEGORY',?,?,?,true,0) ON DUPLICATE KEY UPDATE id=id
                """, i + 1, names[i], names[i].toLowerCase(java.util.Locale.ROOT), icons[i]);
        jdbc.update("""
                INSERT INTO catalog_entries (id,kind,name,normalized_name,icon,active,version)
                SELECT DISTINCT category_id,'CATEGORY',CONCAT('Danh mục #',category_id),
                CONCAT('danh mục #',category_id),'grid',true,0 FROM products WHERE category_id IS NOT NULL
                ON DUPLICATE KEY UPDATE id=id
                """);
        jdbc.update("""
                INSERT INTO catalog_entries (kind,name,normalized_name,icon,active,version)
                SELECT 'BRAND',MIN(TRIM(brand)),LOWER(TRIM(brand)),'box',true,0
                FROM products WHERE brand IS NOT NULL AND TRIM(brand)<>'' GROUP BY LOWER(TRIM(brand))
                ON DUPLICATE KEY UPDATE id=id
                """);
        jdbc.update("""
                UPDATE products p JOIN catalog_entries c ON c.kind='BRAND'
                AND CONVERT(c.normalized_name USING utf8mb4) COLLATE utf8mb4_unicode_ci
                =CONVERT(LOWER(TRIM(p.brand)) USING utf8mb4) COLLATE utf8mb4_unicode_ci
                SET p.brand_id=c.id,p.brand=c.name
                WHERE p.brand_id IS NULL
                """);
    }
}
