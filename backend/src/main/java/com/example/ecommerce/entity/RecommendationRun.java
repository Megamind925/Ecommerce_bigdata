package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/*
 * Lịch sử mỗi lần Spark huấn luyện ALS. Spark chỉ thêm dòng mới, không ghi đè.
 * pipeline: SHOP | DATASET | SCALE; status: SUCCESS | FAILED | SKIPPED.
 */
@Entity
@Table(
        name = "recommendation_runs",
        indexes = @Index(name = "idx_runs_pipeline_status_finished", columnList = "pipeline,status,finished_at")
)
public class RecommendationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "run_id")
    private Long runId;

    @Column(name = "pipeline", length = 16, nullable = false)
    private String pipeline;

    @Column(name = "status", length = 16, nullable = false)
    private String status;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    // Kích thước dữ liệu
    @Column(name = "input_events")
    private Long inputEvents;

    @Column(name = "interactions")
    private Long interactions;

    @Column(name = "users")
    private Long users;

    @Column(name = "items")
    private Long items;

    @Column(name = "partitions")
    private Integer partitionCount;

    // Thời gian từng bước (ms)
    @Column(name = "read_ms")
    private Long readMs;

    @Column(name = "train_ms")
    private Long trainMs;

    @Column(name = "recommend_ms")
    private Long recommendMs;

    @Column(name = "write_ms")
    private Long writeMs;

    // Cấu hình đã dùng
    @Column(name = "weight_view")
    private Double weightView;

    @Column(name = "weight_cart")
    private Double weightCart;

    @Column(name = "weight_purchase")
    private Double weightPurchase;

    @Column(name = "weight_cancel")
    private Double weightCancel;

    @Column(name = "alpha")
    private Double alpha;

    @Column(name = "rank_param")
    private Integer rankParam;

    @Column(name = "reg_param")
    private Double regParam;

    // Kết quả trên dataset
    @Column(name = "view_purchase_rate")
    private Double viewPurchaseRate;

    @Column(name = "cart_purchase_rate")
    private Double cartPurchaseRate;

    @Column(name = "precision_at_10")
    private Double precisionAt10;

    @Column(name = "baseline_precision_at_10")
    private Double baselinePrecisionAt10;

    public Long getRunId() { return runId; }
    public void setRunId(Long runId) { this.runId = runId; }
    public String getPipeline() { return pipeline; }
    public void setPipeline(String pipeline) { this.pipeline = pipeline; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public Long getInputEvents() { return inputEvents; }
    public void setInputEvents(Long inputEvents) { this.inputEvents = inputEvents; }
    public Long getInteractions() { return interactions; }
    public void setInteractions(Long interactions) { this.interactions = interactions; }
    public Long getUsers() { return users; }
    public void setUsers(Long users) { this.users = users; }
    public Long getItems() { return items; }
    public void setItems(Long items) { this.items = items; }
    public Integer getPartitionCount() { return partitionCount; }
    public void setPartitionCount(Integer partitionCount) { this.partitionCount = partitionCount; }
    public Long getReadMs() { return readMs; }
    public void setReadMs(Long readMs) { this.readMs = readMs; }
    public Long getTrainMs() { return trainMs; }
    public void setTrainMs(Long trainMs) { this.trainMs = trainMs; }
    public Long getRecommendMs() { return recommendMs; }
    public void setRecommendMs(Long recommendMs) { this.recommendMs = recommendMs; }
    public Long getWriteMs() { return writeMs; }
    public void setWriteMs(Long writeMs) { this.writeMs = writeMs; }
    public Double getWeightView() { return weightView; }
    public void setWeightView(Double weightView) { this.weightView = weightView; }
    public Double getWeightCart() { return weightCart; }
    public void setWeightCart(Double weightCart) { this.weightCart = weightCart; }
    public Double getWeightPurchase() { return weightPurchase; }
    public void setWeightPurchase(Double weightPurchase) { this.weightPurchase = weightPurchase; }
    public Double getWeightCancel() { return weightCancel; }
    public void setWeightCancel(Double weightCancel) { this.weightCancel = weightCancel; }
    public Double getAlpha() { return alpha; }
    public void setAlpha(Double alpha) { this.alpha = alpha; }
    public Integer getRankParam() { return rankParam; }
    public void setRankParam(Integer rankParam) { this.rankParam = rankParam; }
    public Double getRegParam() { return regParam; }
    public void setRegParam(Double regParam) { this.regParam = regParam; }
    public Double getViewPurchaseRate() { return viewPurchaseRate; }
    public void setViewPurchaseRate(Double viewPurchaseRate) { this.viewPurchaseRate = viewPurchaseRate; }
    public Double getCartPurchaseRate() { return cartPurchaseRate; }
    public void setCartPurchaseRate(Double cartPurchaseRate) { this.cartPurchaseRate = cartPurchaseRate; }
    public Double getPrecisionAt10() { return precisionAt10; }
    public void setPrecisionAt10(Double precisionAt10) { this.precisionAt10 = precisionAt10; }
    public Double getBaselinePrecisionAt10() { return baselinePrecisionAt10; }
    public void setBaselinePrecisionAt10(Double baselinePrecisionAt10) { this.baselinePrecisionAt10 = baselinePrecisionAt10; }
}
