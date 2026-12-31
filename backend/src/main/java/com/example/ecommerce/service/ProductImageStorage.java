package com.example.ecommerce.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.UUID;

/*
 * Lưu ảnh sản phẩm do admin tải lên vào thư mục uploads/products.
 * Loại ảnh được xác định bằng các byte đầu file (không tin đuôi file hay
 * Content-Type do trình duyệt gửi), tên file là UUID nên không đoán hay ghi đè được.
 */
@Service
public class ProductImageStorage {

    public static final long MAX_BYTES = 2L * 1024 * 1024;
    public static final String URL_PREFIX = "/uploads/products/";

    private final Path directory;

    public ProductImageStorage(@Value("${app.uploads.dir:uploads}") String uploadRoot) {
        this.directory = Path.of(uploadRoot).toAbsolutePath().normalize().resolve("products");
    }

    public String store(MultipartFile file) {
        if (file == null || file.isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn một file ảnh.");
        if (file.getSize() > MAX_BYTES)
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Ảnh tối đa 2 MB.");

        String extension = detectExtension(file);
        Path target = directory.resolve(UUID.randomUUID() + "." + extension);
        try {
            Files.createDirectories(directory);
            Path temp = Files.createTempFile(directory, "upload-", ".tmp");
            try (InputStream input = file.getInputStream()) {
                Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Không thể lưu ảnh. Vui lòng thử lại.", exception);
        }
        return URL_PREFIX + target.getFileName();
    }

    public Path directory() {
        return directory;
    }

    private static String detectExtension(MultipartFile file) {
        byte[] head = new byte[12];
        int read;
        try (InputStream input = file.getInputStream()) {
            read = input.readNBytes(head, 0, head.length);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không đọc được file ảnh.", exception);
        }
        if (read >= 3 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF)
            return "jpg";
        if (read >= 8 && Arrays.equals(Arrays.copyOf(head, 8),
                new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}))
            return "png";
        if (read >= 12 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P')
            return "webp";
        throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Chỉ nhận ảnh JPG, PNG hoặc WEBP.");
    }
}
