package com.example.ecommerce.service;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.entity.CheckoutRequest;
import com.example.ecommerce.repository.CheckoutRequestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.stream.Collectors;

@Service
public class CheckoutRequestService {
    private final JdbcTemplate jdbc;
    private final CheckoutRequestRepository requests;
    public CheckoutRequestService(JdbcTemplate jdbc, CheckoutRequestRepository requests) { this.jdbc = jdbc; this.requests = requests; }
    @Transactional(propagation = Propagation.MANDATORY)
    public CheckoutRequest reserve(Long userId, String key, CreateOrderRequest request) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{16,100}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu mã yêu cầu đặt hàng hợp lệ. Vui lòng tải lại trang đặt hàng.");
        String requestKey = userId + ":" + key;
        String items = request.items().stream().map(item -> item.productId() + ":" + item.quantity() + ":"
                + item.expectedUnitPrice().stripTrailingZeros().toPlainString()).sorted().collect(Collectors.joining("|"));
        String fingerprint = hash(part(request.customerName()) + part(request.phone()) + part(request.shippingAddress()) + part(items));
        jdbc.update("""
                INSERT INTO checkout_requests (request_key,payload_hash,created_at) VALUES (?,?,?)
                ON DUPLICATE KEY UPDATE request_key=request_key
                """, requestKey, fingerprint, LocalDateTime.now());
        CheckoutRequest stored = requests.findForUpdate(requestKey).orElseThrow();
        if (!stored.getPayloadHash().equals(fingerprint))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã đặt hàng đã được dùng cho nội dung khác. Hãy kiểm tra lịch sử đơn hàng.");
        return stored;
    }
    private static String part(String value) { String text = value.trim(); return text.length() + ":" + text; }
    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
