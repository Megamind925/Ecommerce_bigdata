import { useEffect, useState } from "react";
import api from "../api/api";
import Icon from "./Icon";
import PageState from "./PageState";
import { formatNumber } from "../lib/commerce";

const BASE = "/bigdata/recommendations";
const sources = [
  ["status", `${BASE}/status`],
  ["evaluation", `${BASE}/evaluation`],
  ["scale", `${BASE}/scale`],
  ["runs", `${BASE}/runs`, { pipeline: "SHOP", limit: 20 }],
  ["samples", `${BASE}/similar-samples`],
];
const stages = [
  ["readMs", "Đọc HDFS + tính điểm", "stage-read"],
  ["trainMs", "Huấn luyện ALS", "stage-train"],
  ["recommendMs", "Tính gợi ý + đánh giá", "stage-recommend"],
];
const statusLabels = { SUCCESS: "Thành công", FAILED: "Lỗi", SKIPPED: "Bỏ qua" };
const relative = new Intl.RelativeTimeFormat("vi", { numeric: "auto" });

function timeAgo(value) {
  if (!value) return "chưa có";
  const minutes = Math.round((new Date(value).getTime() - Date.now()) / 60000);
  if (Math.abs(minutes) < 60) return relative.format(minutes, "minute");
  const hours = Math.round(minutes / 60);
  if (Math.abs(hours) < 48) return relative.format(hours, "hour");
  return relative.format(Math.round(hours / 24), "day");
}

const seconds = (ms) => (ms == null ? "—" : `${(ms / 1000).toFixed(1)} s`);
const percent = (value) => (value == null ? "—" : `${(value * 100).toFixed(2)}%`);
const decimal = (value, digits = 2) => (value == null ? "—" : Number(value).toFixed(digits));

function Panel({ eyebrow, title, children, wide }) {
  return (
    <section className={`dashboard-panel recommend-panel${wide ? " recommend-wide" : ""}`}>
      <div className="panel-heading">
        <div>
          <span className="eyebrow">{eyebrow}</span>
          <h2>{title}</h2>
        </div>
      </div>
      {children}
    </section>
  );
}

function CommandHint({ title, command }) {
  return (
    <PageState icon="chart" title={title} description="Chạy lệnh sau tại thư mục gốc của dự án:">
      <code className="command-hint">{command}</code>
    </PageState>
  );
}

function SectionError() {
  return <PageState icon="refresh" title="Chưa tải được mục này" description="Nhấn Làm mới để thử lại." />;
}

function StatusBar({ status, loading, onRefresh }) {
  const tone = !status ? "unknown" : status.lastStatus === "FAILED" ? "failed" : status.stale ? "stale" : "ok";
  const label = {
    ok: "Đang hoạt động",
    stale: "Gợi ý đã cũ",
    failed: "Lần chạy gần nhất bị lỗi",
    unknown: "Chưa rõ trạng thái",
  }[tone];
  return (
    <div className={`recommend-status status-${tone}`} role="status">
      <span className="status-dot" />
      <p>
        <strong>{label}</strong>
        <span>
          {" · "}Cập nhật thành công lần cuối {timeAgo(status?.lastSuccessAt)}
          {status?.lastError ? ` · Lỗi: ${status.lastError}` : ""}
        </span>
      </p>
      <button type="button" className="button button-white" disabled={loading} onClick={onRefresh}>
        <Icon name="refresh" size={17} className={loading ? "spinning" : ""} />
        {loading ? "Đang tải..." : "Làm mới"}
      </button>
    </div>
  );
}

function Architecture() {
  return (
    <Panel eyebrow="KIẾN TRÚC HƯỚNG LAMBDA" title="Dữ liệu đi qua hệ thống như thế nào" wide>
      <div className="lambda-flow" aria-label="Sơ đồ kiến trúc">
        <div className="lambda-source">Web → Backend → Kafka → HDFS</div>
        <div className="lambda-layers">
          <div className="lambda-layer">
            <strong>Speed layer</strong>
            <span>kafka_to_hdfs → analytics_streaming → product_statistics</span>
          </div>
          <div className="lambda-layer lambda-batch">
            <strong>Batch layer</strong>
            <span>recommend_shop (ALS, mỗi 30 phút) → user_ / product_recommendations</span>
          </div>
        </div>
        <div className="lambda-source">Serving: MySQL → Spring Boot API → Web</div>
      </div>
    </Panel>
  );
}

function Evaluation({ run }) {
  if (run === undefined) return <Panel eyebrow="DATASET 2019-OCT" title="Đánh giá mô hình"><SectionError /></Panel>;
  if (!run)
    return (
      <Panel eyebrow="DATASET 2019-OCT" title="Đánh giá mô hình">
        <CommandHint
          title="Chưa có kết quả đánh giá"
          command="docker compose --profile bigdata run --rm spark-job recommend-dataset"
        />
      </Panel>
    );
  const als = run.precisionAt10;
  const base = run.baselinePrecisionAt10;
  const top = Math.max(als ?? 0, base ?? 0) || 1;
  const ratio = base > 0 && als != null ? als / base : null;
  return (
    <Panel eyebrow="DATASET 2019-OCT" title="Đánh giá mô hình">
      <div className="precision-bars">
        {[["ALS", als, "tone-view"], ["Phổ biến nhất", base, "tone-purchase"]].map(([name, value, tone]) => (
          <div key={name} className="precision-row">
            <span>{name}</span>
            <div className="bar-track"><span className={`bar-fill ${tone}`} style={{ width: `${((value ?? 0) / top) * 100}%` }} /></div>
            <strong>{percent(value)}</strong>
          </div>
        ))}
      </div>
      <p className="panel-description">
        Precision@10 trên tuần 25–31/10.{" "}
        <strong>{ratio != null && ratio > 1 ? `ALS chính xác gấp ${ratio.toFixed(1)} lần` : "ALS chưa vượt mốc so sánh"}</strong>
      </p>
      <dl className="recommend-facts">
        <div><dt>Xem → mua</dt><dd>{percent(run.viewPurchaseRate)}</dd></div>
        <div><dt>Thêm giỏ → mua</dt><dd>{percent(run.cartPurchaseRate)}</dd></div>
        <div><dt>Trọng số xem / giỏ / mua</dt><dd>{decimal(run.weightView, 1)} / {decimal(run.weightCart, 1)} / {decimal(run.weightPurchase, 1)}</dd></div>
        <div><dt>ALS</dt><dd>rank {run.rankParam} · regParam {run.regParam} · alpha {run.alpha}</dd></div>
        <div><dt>Dữ liệu</dt><dd>{formatNumber(run.inputEvents)} sự kiện · {formatNumber(run.users)} user · {formatNumber(run.items)} sản phẩm · {run.partitionCount} partition</dd></div>
      </dl>
    </Panel>
  );
}

function Scale({ rows }) {
  if (rows === undefined) return <Panel eyebrow="KHẢ NĂNG MỞ RỘNG" title="Thời gian theo số user"><SectionError /></Panel>;
  if (!rows.length)
    return (
      <Panel eyebrow="KHẢ NĂNG MỞ RỘNG" title="Thời gian theo số user">
        <CommandHint
          title="Chưa có lần đo nào"
          command="docker compose --profile bigdata run --rm spark-job recommend-scale"
        />
      </Panel>
    );
  const total = (row) => stages.reduce((sum, [key]) => sum + (row[key] ?? 0), 0);
  const longest = Math.max(...rows.map(total)) || 1;
  return (
    <Panel eyebrow="KHẢ NĂNG MỞ RỘNG" title="Thời gian theo số user">
      <div className="scale-legend">
        {stages.map(([, label, tone]) => <span key={tone}><i className={tone} />{label}</span>)}
      </div>
      <div className="scale-chart">
        {rows.map((row) => (
          <div key={row.runId} className="scale-row">
            <span>{formatNumber(row.users)} user</span>
            <div className="scale-bar" style={{ width: `${(total(row) / longest) * 100}%` }}>
              {stages.map(([key, label, tone]) => (
                <span key={key} className={tone} title={`${label}: ${seconds(row[key])}`} style={{ flexGrow: row[key] ?? 0 }} />
              ))}
            </div>
            <strong>{seconds(total(row))}</strong>
          </div>
        ))}
      </div>
      <div className="table-scroll" tabIndex={0} aria-label="Số liệu khả năng mở rộng">
        <table className="data-table">
          <thead><tr><th>User</th><th className="numeric">Sản phẩm</th><th className="numeric">Tương tác</th>{stages.map(([, label]) => <th key={label} className="numeric">{label}</th>)}</tr></thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.runId}>
                <td>{formatNumber(row.users)}</td>
                <td className="numeric">{formatNumber(row.items)}</td>
                <td className="numeric">{formatNumber(row.interactions)}</td>
                {stages.map(([key]) => <td key={key} className="numeric">{seconds(row[key])}</td>)}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Panel>
  );
}

function Runs({ rows }) {
  return (
    <Panel eyebrow="LỊCH SỬ HUẤN LUYỆN" title="Các lần chạy trên dữ liệu shop" wide>
      {rows === undefined ? <SectionError /> : !rows.length ? (
        <CommandHint title="Chưa có lần chạy nào" command="docker compose --profile bigdata run --rm spark-job recommend" />
      ) : (
        <div className="table-scroll" tabIndex={0} aria-label="Lịch sử huấn luyện">
          <table className="data-table">
            <thead><tr><th>Thời điểm</th><th>Trạng thái</th><th className="numeric">User</th><th className="numeric">Sản phẩm</th><th className="numeric">Tương tác</th><th className="numeric">Tổng thời gian</th><th>Ghi chú</th></tr></thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.runId}>
                  <td>{row.finishedAt ? new Date(row.finishedAt).toLocaleString("vi-VN") : "—"}</td>
                  <td><span className={`run-badge run-${row.status?.toLowerCase()}`}>{statusLabels[row.status] ?? row.status}</span></td>
                  <td className="numeric">{formatNumber(row.users)}</td>
                  <td className="numeric">{formatNumber(row.items)}</td>
                  <td className="numeric">{formatNumber(row.interactions)}</td>
                  <td className="numeric">{seconds((row.readMs ?? 0) + (row.trainMs ?? 0) + (row.recommendMs ?? 0) + (row.writeMs ?? 0))}</td>
                  <td className="run-note">{row.errorMessage ?? ""}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Panel>
  );
}

function Samples({ rows }) {
  const groups = new Map();
  for (const row of rows ?? []) {
    if (!groups.has(row.productId)) groups.set(row.productId, []);
    if (groups.get(row.productId).length < 3) groups.get(row.productId).push(row);
  }
  const label = (brand, category) => `${brand || "không rõ hãng"} · ${category || "không rõ danh mục"}`;
  return (
    <Panel eyebrow="DATASET 2019-OCT" title="Ví dụ sản phẩm tương tự" wide>
      {rows === undefined ? <SectionError /> : !groups.size ? (
        <CommandHint title="Chưa có mẫu sản phẩm tương tự" command="docker compose --profile bigdata run --rm spark-job recommend-dataset" />
      ) : (
        <>
          <p className="panel-description">Mô hình học quan hệ giữa sản phẩm chỉ từ hành vi, không cần khai báo danh mục.</p>
          <ul className="similar-samples">
            {[...groups.values()].map((similar) => (
              <li key={similar[0].productId}>
                <strong>#{similar[0].productId} · {label(similar[0].productBrand, similar[0].productCategory)}</strong>
                <ol>
                  {similar.map((row) => (
                    <li key={row.rankNo}>{label(row.similarBrand, row.similarCategory)} <span>({decimal(row.score)})</span></li>
                  ))}
                </ol>
              </li>
            ))}
          </ul>
        </>
      )}
    </Panel>
  );
}

/*
 * Tab "Khuyến nghị": mỗi mục tự tải dữ liệu, lỗi ở mục nào chỉ ảnh hưởng mục đó.
 * undefined = tải lỗi, null/[] = chưa có dữ liệu.
 */
export default function RecommendationDashboard({ active }) {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [refresh, setRefresh] = useState(0);

  useEffect(() => {
    if (!active) return undefined;
    const controller = new AbortController();
    setLoading(true);
    Promise.allSettled(
      sources.map(([, url, params]) => api.get(url, { params, signal: controller.signal })),
    ).then((results) => {
      if (controller.signal.aborted) return;
      const next = {};
      results.forEach((result, i) => {
        const [key] = sources[i];
        if (result.status === "rejected") next[key] = undefined;
        else next[key] = result.value.status === 204 ? null : result.value.data ?? null;
      });
      setData(next);
      setLoading(false);
    });
    return () => controller.abort();
  }, [active, refresh]);

  if (!data)
    return (
      <div className="dashboard-loading" aria-busy="true" aria-label="Đang tải dữ liệu khuyến nghị">
        <div className="chart-skeleton" />
      </div>
    );

  return (
    <div className="recommend-dashboard">
      <StatusBar status={data.status} loading={loading} onRefresh={() => setRefresh((value) => value + 1)} />
      <div className="recommend-grid">
        <Architecture />
        <Evaluation run={data.evaluation} />
        <Scale rows={data.scale} />
        <Runs rows={data.runs} />
        <Samples rows={data.samples} />
      </div>
    </div>
  );
}
