import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import api from "../api/api";
import Icon from "../components/Icon";
import PageState from "../components/PageState";
import RecommendationDashboard from "../components/RecommendationDashboard";
import { formatNumber, normalizeText } from "../lib/commerce";

const tabs = ["website", "dataset", "recommend"];
const endpoints = [
  ["statistics", "/statistics/products", "hoạt động cửa hàng"],
  ["overview", "/bigdata/overview", "tổng quan dataset"],
  ["events", "/bigdata/events", "phân loại sự kiện"],
  ["funnel", "/bigdata/funnel", "tỷ lệ chuyển đổi"],
  ["brands", "/bigdata/top-brands", "thương hiệu"],
  ["categories", "/bigdata/top-categories", "danh mục"],
  ["products", "/bigdata/top-products", "sản phẩm dataset"],
];
const metrics = [
  { key: "viewCount", label: "Lượt xem", icon: "eye", tone: "view" },
  { key: "cartCount", label: "Thêm vào giỏ", icon: "bag", tone: "cart" },
  { key: "purchaseCount", label: "Lượt mua", icon: "check", tone: "purchase" },
  {
    key: "purchaseQuantity",
    label: "Số lượng đã bán",
    icon: "box",
    tone: "quantity",
  },
];
const eventLabels = {
  VIEW: "Lượt xem",
  ADD_TO_CART: "Thêm vào giỏ",
  PURCHASE: "Lượt mua",
};
const dateLabel = (value) =>
  value
    ? new Date(value).toLocaleString("vi-VN", {
        dateStyle: "short",
        timeStyle: "short",
      })
    : "Chưa có dữ liệu";

function StatCard({ label, value, icon, tone = "view", note }) {
  return (
    <article className={`stat-card stat-${tone}`}>
      <div className="stat-card-top">
        <span>{label}</span>
        <span className="stat-icon">
          <Icon name={icon} size={20} />
        </span>
      </div>
      <strong>{value == null ? "—" : formatNumber(value)}</strong>
      <p>{note}</p>
    </article>
  );
}

function ChartBars({ rows, nameKey, valueKey, tone = "view" }) {
  const max = Math.max(1, ...rows.map((row) => Number(row[valueKey]) || 0));
  return (
    <div className="horizontal-chart">
      {rows.map((row, index) => (
        <div className="bar-row" key={`${row[nameKey]}-${index}`}>
          <div className="bar-label">
            <span title={String(row[nameKey])}>
              {row[nameKey] || "Chưa phân loại"}
            </span>
            <strong>{formatNumber(row[valueKey])}</strong>
          </div>
          <div className="bar-track">
            <div
              className={`bar-fill tone-${tone}`}
              style={{
                width: `${(Math.max(0, Number(row[valueKey]) || 0) / max) * 100}%`,
              }}
            />
          </div>
        </div>
      ))}
    </div>
  );
}

function EventChart({ events }) {
  const total = events.reduce(
    (sum, row) => sum + (Number(row.eventCount) || 0),
    0,
  );
  let offset = 0;
  return (
    <div className="event-chart">
      <div className="donut-wrap">
        <svg
          viewBox="0 0 160 160"
          role="img"
          aria-label={events
            .map(
              (row) =>
                `${eventLabels[row.eventType] || row.eventType}: ${formatNumber(row.eventCount)}`,
            )
            .join(", ")}
        >
          <circle
            className="donut-base"
            cx="80"
            cy="80"
            r="60"
            fill="none"
            strokeWidth="17"
          />
          {events.map((row, i) => {
            const length =
              total > 0
                ? (Math.max(0, Number(row.eventCount) || 0) / total) * 376.991
                : 0;
            const start = offset;
            offset += length;
            return (
              <circle
                key={row.eventType}
                className={`donut-segment segment-${i % 3}`}
                cx="80"
                cy="80"
                r="60"
                fill="none"
                strokeWidth="17"
                strokeDasharray={`${length} ${376.991 - length}`}
                strokeDashoffset={-start}
                transform="rotate(-90 80 80)"
              />
            );
          })}
        </svg>
        <div className="donut-total">
          <strong>{formatNumber(total)}</strong>
          <span>sự kiện</span>
        </div>
      </div>
      <div className="chart-legend">
        {events.map((row, i) => (
          <div key={row.eventType}>
            <span className={`legend-dot segment-${i % 3}`} />
            <span>{eventLabels[row.eventType] || row.eventType}</span>
            <strong>{formatNumber(row.eventCount)}</strong>
            <small>
              {total > 0
                ? ((Number(row.eventCount) / total) * 100).toFixed(1)
                : "0"}
              %
            </small>
          </div>
        ))}
      </div>
    </div>
  );
}

function DatasetDetails({ rows, nameKey }) {
  return (
    <details className="dataset-details">
      <summary>Xem số liệu chi tiết ({rows.length})</summary>
      <div
        className="table-scroll"
        role="region"
        aria-label={`Chi tiết ${nameKey === "brand" ? "thương hiệu" : "danh mục"}, có thể cuộn ngang`}
        tabIndex={0}
      >
        <table className="data-table">
          <thead>
            <tr>
              <th scope="col">
                {nameKey === "brand" ? "Thương hiệu" : "Danh mục"}
              </th>
              <th scope="col" className="numeric">
                Lượt xem
              </th>
              <th scope="col" className="numeric">
                Thêm vào giỏ
              </th>
              <th scope="col" className="numeric">
                Lượt mua
              </th>
              {nameKey === "brand" && (
                <th scope="col" className="numeric">
                  Doanh thu
                </th>
              )}
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row[nameKey]}>
                <td>{row[nameKey] || "Chưa phân loại"}</td>
                <td className="numeric">{formatNumber(row.views)}</td>
                <td className="numeric">{formatNumber(row.carts)}</td>
                <td className="numeric">{formatNumber(row.purchases)}</td>
                {nameKey === "brand" && (
                  <td className="numeric">
                    {row.purchaseRevenue == null
                      ? "—"
                      : Number(row.purchaseRevenue).toLocaleString("vi-VN", {
                          maximumFractionDigits: 2,
                        })}
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {nameKey === "brand" && (
        <p className="chart-note">Doanh thu theo đơn vị giá của dataset.</p>
      )}
    </details>
  );
}

export default function AdminDashboardPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [errors, setErrors] = useState([]);
  const [refresh, setRefresh] = useState(0);
  const [loadedAt, setLoadedAt] = useState(null);
  const tab = tabs.includes(searchParams.get("tab")) ? searchParams.get("tab") : "website";
  const [chartMetric, setChartMetric] = useState("viewCount");
  const [query, setQuery] = useState("");
  const [sort, setSort] = useState({ key: "viewCount", direction: "desc" });

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    Promise.allSettled(
      endpoints.map(([, url]) => api.get(url, { signal: controller.signal })),
    ).then((results) => {
      if (controller.signal.aborted) return;
      const next = {};
      const failed = [];
      results.forEach((result, i) => {
        const [key, , label] = endpoints[i];
        if (result.status === "fulfilled") next[key] = result.value.data;
        else {
          next[key] = null;
          failed.push(label);
        }
      });
      setData(next);
      setErrors(failed);
      if (failed.length < endpoints.length) setLoadedAt(new Date());
      setLoading(false);
    });
    return () => controller.abort();
  }, [refresh]);

  const statistics = Array.isArray(data?.statistics) ? data.statistics : [];
  const events = Array.isArray(data?.events) ? data.events : [];
  const brands = Array.isArray(data?.brands) ? data.brands : [];
  const categories = Array.isArray(data?.categories) ? data.categories : [];
  const datasetProducts = Array.isArray(data?.products) ? data.products : [];
  const totals = Object.fromEntries(
    metrics.map(({ key }) => [
      key,
      statistics.reduce((sum, row) => sum + (Number(row[key]) || 0), 0),
    ]),
  );
  const chartRows = [...statistics]
    .sort((a, b) => Number(b[chartMetric] || 0) - Number(a[chartMetric] || 0))
    .slice(0, 5);
  const tableRows = statistics
    .filter((row) =>
      normalizeText(`${row.productName} ${row.productId}`).includes(
        normalizeText(query),
      ),
    )
    .sort((a, b) => {
      const compared =
        sort.key === "productName"
          ? String(a.productName).localeCompare(String(b.productName), "vi")
          : Number(a[sort.key] || 0) - Number(b[sort.key] || 0);
      return sort.direction === "asc" ? compared : -compared;
    });
  const totalInteractions =
    totals.viewCount + totals.cartCount + totals.purchaseCount;
  const currentMetric = metrics.find((metric) => metric.key === chartMetric);
  const latestStatistics = statistics
    .map((row) => row.updatedAt)
    .filter(Boolean)
    .sort()
    .at(-1);

  function changeSort(key) {
    setSort((previous) => ({
      key,
      direction:
        previous.key === key && previous.direction === "desc" ? "asc" : "desc",
    }));
  }
  function csvCell(value) {
    let cell = String(value ?? "");
    if (typeof value === "string" && /^[=+@\-\t\r]/.test(cell))
      cell = "'" + cell;
    return '"' + cell.replace(/"/g, '""') + '"';
  }
  function exportCsv() {
    const rows = [
      [
        "Mã sản phẩm",
        "Sản phẩm",
        ...metrics.map((metric) => metric.label),
        "Cập nhật",
      ],
      ...tableRows.map((row) => [
        row.productId,
        row.productName,
        ...metrics.map((metric) => row[metric.key] || 0),
        row.updatedAt || "",
      ]),
    ];
    const url = URL.createObjectURL(
      new Blob(
        ["\uFEFF" + rows.map((row) => row.map(csvCell).join(",")).join("\r\n")],
        { type: "text/csv;charset=utf-8;" },
      ),
    );
    const link = document.createElement("a");
    link.href = url;
    link.download = "electrostore-thong-ke-san-pham.csv";
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  function changeTab(nextTab) {
    setSearchParams(
      (previous) => {
        const next = new URLSearchParams(previous);
        if (nextTab === "website") next.delete("tab");
        else next.set("tab", nextTab);
        return next;
      },
      { replace: true },
    );
  }

  function tabKeys(event) {
    if (["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) {
      event.preventDefault();
      const index = tabs.indexOf(tab);
      const next =
        event.key === "Home"
          ? tabs[0]
          : event.key === "End"
            ? tabs[tabs.length - 1]
            : tabs[(index + (event.key === "ArrowRight" ? 1 : tabs.length - 1)) % tabs.length];
      changeTab(next);
      document.getElementById(`tab-${next}`)?.focus();
    }
  }

  return (
    <main className="container admin-dashboard">
      <div className="dashboard-breadcrumb">
        <Link to="/">ElectroStore</Link>
        <Icon name="chevron" size={13} />
        <span>Quản trị</span>
        <Icon name="chevron" size={13} />
        <span>Tổng quan</span>
      </div>
      <div className="dashboard-heading">
        <div>
          <span className="eyebrow">GÓC NHÌN DỮ LIỆU</span>
          <h1>
            {tab === "dataset"
              ? "Thống kê dataset"
              : tab === "recommend"
                ? "Hệ thống khuyến nghị"
                : "Toàn cảnh cửa hàng"}
            <span>.</span>
          </h1>
          <p>
            {tab === "dataset"
              ? "Phân tích hành vi mua sắm từ dataset tháng 10/2019."
              : tab === "recommend"
                ? "Gợi ý sản phẩm từ hành vi người dùng bằng Spark MLlib (ALS)."
                : "Hiểu hành vi mua sắm. Đưa ra lựa chọn tốt hơn."}
          </p>
        </div>
        <div className="dashboard-heading-actions" hidden={tab === "recommend"}>
          <span className="last-refresh">
            {loadedAt
              ? `Lần tải gần nhất: ${loadedAt.toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit" })}`
              : "Đang kết nối dữ liệu..."}
          </span>
          <button
            type="button"
            className="button button-white"
            disabled={loading}
            onClick={() => setRefresh((value) => value + 1)}
          >
            <Icon
              name="refresh"
              size={17}
              className={loading ? "spinning" : ""}
            />
            {loading ? "Đang tải..." : "Làm mới"}
          </button>
        </div>
      </div>
      <div className="dashboard-tabs" role="tablist" aria-label="Nguồn dữ liệu">
        <button
          id="tab-website"
          type="button"
          role="tab"
          aria-selected={tab === "website"}
          aria-controls="panel-website"
          tabIndex={tab === "website" ? 0 : -1}
          onKeyDown={tabKeys}
          onClick={() => changeTab("website")}
        >
          <Icon name="chart" size={18} />
          Hoạt động cửa hàng
        </button>
        <button
          id="tab-dataset"
          type="button"
          role="tab"
          aria-selected={tab === "dataset"}
          aria-controls="panel-dataset"
          tabIndex={tab === "dataset" ? 0 : -1}
          onKeyDown={tabKeys}
          onClick={() => changeTab("dataset")}
        >
          <Icon name="box" size={18} />
          Dataset Big Data
        </button>
        <button
          id="tab-recommend"
          type="button"
          role="tab"
          aria-selected={tab === "recommend"}
          aria-controls="panel-recommend"
          tabIndex={tab === "recommend" ? 0 : -1}
          onKeyDown={tabKeys}
          onClick={() => changeTab("recommend")}
        >
          <Icon name="bolt" size={18} />
          Khuyến nghị
        </button>
        <span className="data-source-note">
          <span className="status-dot" />
          {tab === "website"
            ? "Thống kê website"
            : tab === "recommend"
              ? "Spark MLlib ALS"
              : "Dataset 2019-Oct"}
        </span>
      </div>
      <section
        id="panel-recommend"
        role="tabpanel"
        aria-labelledby="tab-recommend"
        hidden={tab !== "recommend"}
      >
        <RecommendationDashboard active={tab === "recommend"} />
      </section>
      {tab !== "recommend" && errors.length > 0 && errors.length < endpoints.length && (
        <div className="notice-banner" role="alert">
          Một phần dữ liệu chưa tải được: {errors.join(", ")}. Bạn có thể làm
          mới để thử lại.
        </div>
      )}
      {tab === "recommend" ? null : !data && loading ? (
        <div
          className="dashboard-loading"
          aria-busy="true"
          aria-label="Đang tải dashboard"
        >
          <div className="stat-grid">
            {metrics.map((metric) => (
              <div key={metric.key} className="stat-skeleton" />
            ))}
          </div>
          <div className="chart-skeleton" />
        </div>
      ) : errors.length === endpoints.length ? (
        <PageState
          title="Chưa thể kết nối dữ liệu"
          description="Vui lòng kiểm tra kết nối hoặc thử tải lại dashboard."
          icon="refresh"
          action={() => setRefresh((value) => value + 1)}
        />
      ) : (
        <>
          <section
            id="panel-website"
            role="tabpanel"
            aria-labelledby="tab-website"
            hidden={tab !== "website"}
            tabIndex={0}
          >
            {data?.overview && (
              <div className="dataset-notice dataset-shortcut">
                <Icon name="box" size={22} />
                <p>
                  <strong>Dataset 2019-Oct đã có số liệu thống kê</strong>
                  <span>
                    {formatNumber(data.overview.totalEvents)} sự kiện ·{" "}
                    {formatNumber(data.overview.uniqueUsers)} người dùng ·{" "}
                    {formatNumber(data.overview.uniqueProducts)} sản phẩm
                  </span>
                </p>
                <button
                  type="button"
                  className="button button-white"
                  onClick={() => {
                    changeTab("dataset");
                    document.getElementById("tab-dataset")?.focus();
                  }}
                >
                  Xem thống kê dataset <Icon name="arrow" size={16} />
                </button>
              </div>
            )}
            <div className="stat-grid">
              {metrics.map((metric) => (
                <StatCard
                  key={metric.key}
                  {...metric}
                  value={data?.statistics == null ? null : totals[metric.key]}
                  note={
                    metric.key === "purchaseQuantity"
                      ? "Tổng số sản phẩm được đặt mua"
                      : "Tổng hợp từ hoạt động website"
                  }
                />
              ))}
            </div>
            <div className="dashboard-split chart-split">
              <section className="dashboard-panel">
                <div className="panel-heading">
                  <div>
                    <span className="eyebrow">HIỆU SUẤT SẢN PHẨM</span>
                    <h2>Điểm đến được quan tâm</h2>
                  </div>
                  <label className="compact-select">
                    <span className="sr-only">Chỉ số biểu đồ sản phẩm</span>
                    <select
                      value={chartMetric}
                      onChange={(event) => setChartMetric(event.target.value)}
                    >
                      {metrics.slice(0, 3).map((metric) => (
                        <option key={metric.key} value={metric.key}>
                          {metric.label}
                        </option>
                      ))}
                    </select>
                  </label>
                </div>
                <p className="panel-description">
                  5 sản phẩm có {currentMetric.label.toLowerCase()} nhiều nhất.
                </p>
                {statistics.length ? (
                  <ChartBars
                    rows={chartRows}
                    nameKey="productName"
                    valueKey={chartMetric}
                    tone={currentMetric.tone}
                  />
                ) : (
                  <PageState
                    title="Chưa có hoạt động"
                    description="Biểu đồ sẽ xuất hiện khi có dữ liệu thống kê sản phẩm."
                  />
                )}
              </section>
              <section className="dashboard-panel">
                <div className="panel-heading">
                  <div>
                    <span className="eyebrow">HÀNH VI MUA SẮM</span>
                    <h2>Từ xem đến mua</h2>
                  </div>
                  <Icon name="bag" />
                </div>
                <p className="panel-description">
                  Phân bố sự kiện trên cửa hàng.
                </p>
                {totalInteractions > 0 ? (
                  <EventChart
                    events={metrics.slice(0, 3).map((metric, i) => ({
                      eventType: ["VIEW", "ADD_TO_CART", "PURCHASE"][i],
                      eventCount: totals[metric.key],
                    }))}
                  />
                ) : (
                  <PageState
                    title="Chưa có sự kiện"
                    description="Lượt xem, thêm giỏ và mua hàng sẽ được hiển thị tại đây."
                  />
                )}
              </section>
            </div>
            <section className="dashboard-panel statistics-panel">
              <div className="panel-heading">
                <div>
                  <span className="eyebrow">CHI TIẾT HOẠT ĐỘNG</span>
                  <h2>Thống kê sản phẩm</h2>
                </div>
                <button
                  type="button"
                  className="button button-white"
                  onClick={exportCsv}
                  disabled={!tableRows.length}
                >
                  <Icon name="download" size={17} />
                  Xuất CSV
                </button>
              </div>
              <div className="table-toolbar">
                <div className="catalog-query">
                  <Icon name="search" size={18} />
                  <label htmlFor="statistics-search" className="sr-only">
                    Tìm sản phẩm trong thống kê
                  </label>
                  <input
                    id="statistics-search"
                    type="search"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                    placeholder="Tìm theo tên hoặc mã sản phẩm..."
                  />
                </div>
                <span>{tableRows.length} sản phẩm</span>
              </div>
              <div
                className="table-scroll"
                role="region"
                aria-label="Bảng thống kê sản phẩm, có thể cuộn ngang"
                tabIndex={0}
              >
                <table className="data-table">
                  <thead>
                    <tr>
                      <th
                        scope="col"
                        aria-sort={
                          sort.key === "productName"
                            ? sort.direction === "asc"
                              ? "ascending"
                              : "descending"
                            : undefined
                        }
                      >
                        <button
                          type="button"
                          onClick={() => changeSort("productName")}
                        >
                          Sản phẩm{" "}
                          {sort.key === "productName"
                            ? sort.direction === "asc"
                              ? "↑"
                              : "↓"
                            : "↕"}
                        </button>
                      </th>
                      {metrics.map((metric) => (
                        <th
                          key={metric.key}
                          scope="col"
                          className="numeric"
                          aria-sort={
                            sort.key === metric.key
                              ? sort.direction === "asc"
                                ? "ascending"
                                : "descending"
                              : undefined
                          }
                        >
                          <button
                            type="button"
                            onClick={() => changeSort(metric.key)}
                          >
                            {metric.label}{" "}
                            {sort.key === metric.key
                              ? sort.direction === "asc"
                                ? "↑"
                                : "↓"
                              : "↕"}
                          </button>
                        </th>
                      ))}
                      <th scope="col">Cập nhật</th>
                    </tr>
                  </thead>
                  <tbody>
                    {tableRows.map((row) => (
                      <tr key={row.productId}>
                        <td>
                          <Link
                            className="table-product-link"
                            to={`/products/${row.productId}`}
                          >
                            {row.productName}
                          </Link>
                          <small className="table-subtitle">
                            SP-{String(row.productId).padStart(3, "0")}
                          </small>
                        </td>
                        {metrics.map((metric) => (
                          <td key={metric.key} className="numeric">
                            {formatNumber(row[metric.key])}
                          </td>
                        ))}
                        <td className="table-date">
                          {dateLabel(row.updatedAt)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                {!tableRows.length && (
                  <PageState
                    icon="search"
                    title={
                      query
                        ? "Không tìm thấy sản phẩm"
                        : "Chưa có thống kê sản phẩm"
                    }
                    description={
                      query
                        ? "Thử tìm kiếm bằng tên khác hoặc mã sản phẩm."
                        : "Các sản phẩm sẽ xuất hiện khi có hoạt động mua sắm."
                    }
                  />
                )}
              </div>
              <div className="table-footer">
                <span>
                  {tableRows.length} / {statistics.length} sản phẩm
                </span>
                <span>Cập nhật dữ liệu: {dateLabel(latestStatistics)}</span>
              </div>
            </section>
          </section>
          <section
            id="panel-dataset"
            role="tabpanel"
            aria-labelledby="tab-dataset"
            hidden={tab !== "dataset"}
            tabIndex={0}
          >
            <div className="dataset-notice">
              <Icon name="box" size={19} />
              <p>
                <strong>Dataset thương mại điện tử · Tháng 10/2019</strong>
                <span>
                  Dữ liệu phân tích độc lập với hoạt động mua sắm trên website.
                  Cập nhật: {dateLabel(data?.overview?.updatedAt)}.
                </span>
              </p>
            </div>
            <div className="stat-grid">
              {[
                ["Tổng sự kiện", "totalEvents", "chart"],
                ["Người dùng", "uniqueUsers", "user"],
                ["Sản phẩm", "uniqueProducts", "box"],
                ["Danh mục", "uniqueCategories", "grid"],
              ].map(([label, key, icon], i) => (
                <StatCard
                  key={key}
                  label={label}
                  value={data?.overview?.[key]}
                  icon={icon}
                  tone={metrics[i].tone}
                  note={
                    i === 0
                      ? "Tổng số bản ghi sự kiện"
                      : "Số lượng duy nhất, ước tính"
                  }
                />
              ))}
            </div>
            <div className="dashboard-split">
              <section className="dashboard-panel">
                <div className="panel-heading">
                  <div>
                    <span className="eyebrow">CẤU TRÚC DỮ LIỆU</span>
                    <h2>Phân bố sự kiện</h2>
                  </div>
                </div>
                {events.length ? (
                  <EventChart events={events} />
                ) : (
                  <PageState
                    title="Chưa có dữ liệu sự kiện"
                    description="Hãy kiểm tra lại sau khi dataset được phân tích."
                  />
                )}
              </section>
              <section className="dashboard-panel">
                <div className="panel-heading">
                  <div>
                    <span className="eyebrow">CHUYỂN ĐỔI</span>
                    <h2>Hành trình mua sắm</h2>
                  </div>
                </div>
                {data?.funnel ? (
                  <>
                    <div className="funnel-steps">
                      {[
                        ["Xem sản phẩm", "views"],
                        ["Thêm vào giỏ", "carts"],
                        ["Mua hàng", "purchases"],
                      ].map(([label, key], i) => (
                        <div key={key} className={`funnel-step step-${i}`}>
                          <span>
                            0{i + 1} / {label}
                          </span>
                          <strong>{formatNumber(data.funnel[key])}</strong>
                        </div>
                      ))}
                    </div>
                    <div className="conversion-grid">
                      {[
                        ["Xem → Giỏ", "viewToCartRate"],
                        ["Giỏ → Mua", "cartToPurchaseRate"],
                        ["Xem → Mua", "viewToPurchaseRate"],
                      ].map(([label, key]) => (
                        <div key={key}>
                          <span>{label}</span>
                          <strong>
                            {Number(data.funnel[key] || 0).toLocaleString(
                              "vi-VN",
                              { maximumFractionDigits: 2 },
                            )}
                            %
                          </strong>
                        </div>
                      ))}
                    </div>
                    <p className="chart-note">
                      Tỷ lệ tính trên số sự kiện, không phải tỷ lệ người dùng
                      duy nhất.
                    </p>
                  </>
                ) : (
                  <PageState
                    title="Chưa có dữ liệu chuyển đổi"
                    description="Các chỉ số sẽ xuất hiện khi có kết quả phân tích."
                  />
                )}
              </section>
            </div>
            <div className="dashboard-split">
              {[
                ["Thương hiệu được mua nhiều", brands, "brand"],
                ["Danh mục được mua nhiều", categories, "category"],
              ].map(([title, rows, key]) => (
                <section className="dashboard-panel" key={key}>
                  <div className="panel-heading">
                    <div>
                      <span className="eyebrow">TOP DATASET</span>
                      <h2>{title}</h2>
                    </div>
                    <span className="panel-badge">Lượt mua</span>
                  </div>
                  {rows.length ? (
                    <>
                      <ChartBars
                        rows={[...rows]
                          .sort(
                            (a, b) => Number(b.purchases) - Number(a.purchases),
                          )
                          .slice(0, 6)}
                        nameKey={key}
                        valueKey="purchases"
                        tone={key === "brand" ? "view" : "cart"}
                      />
                      <DatasetDetails rows={rows} nameKey={key} />
                    </>
                  ) : (
                    <PageState
                      title="Chưa có dữ liệu"
                      description="Hãy quay lại sau khi dataset được xử lý."
                    />
                  )}
                </section>
              ))}
            </div>
            <section className="dashboard-panel statistics-panel">
              <div className="panel-heading">
                <div>
                  <span className="eyebrow">SẢN PHẨM DATASET</span>
                  <h2>Những lựa chọn dẫn đầu</h2>
                </div>
                <span className="panel-badge">
                  Top {datasetProducts.length}
                </span>
              </div>
              <div
                className="table-scroll"
                role="region"
                aria-label="Bảng sản phẩm dataset, có thể cuộn ngang"
                tabIndex={0}
              >
                <table className="data-table">
                  <thead>
                    <tr>
                      <th scope="col">Xếp hạng</th>
                      <th scope="col">Mã sản phẩm</th>
                      <th scope="col">Thương hiệu</th>
                      <th scope="col">Danh mục</th>
                      <th scope="col" className="numeric">
                        Lượt xem
                      </th>
                      <th scope="col" className="numeric">
                        Thêm vào giỏ
                      </th>
                      <th scope="col" className="numeric">
                        Lượt mua
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {datasetProducts.map((row, i) => (
                      <tr key={row.productId}>
                        <td>
                          <span
                            className={`rank-number${i < 3 ? " rank-top" : ""}`}
                          >
                            {String(i + 1).padStart(2, "0")}
                          </span>
                        </td>
                        <td>
                          <strong>#{row.productId}</strong>
                        </td>
                        <td>{row.brand || "Chưa phân loại"}</td>
                        <td>{row.categoryCode || "Chưa phân loại"}</td>
                        <td className="numeric">{formatNumber(row.views)}</td>
                        <td className="numeric">{formatNumber(row.carts)}</td>
                        <td className="numeric">
                          <strong>{formatNumber(row.purchases)}</strong>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                {!datasetProducts.length && (
                  <PageState
                    title="Chưa có sản phẩm dataset"
                    description="Kết quả xếp hạng sẽ xuất hiện sau khi phân tích dataset."
                  />
                )}
              </div>
            </section>
          </section>
        </>
      )}
      <p className="dashboard-footnote">
        <Icon name="chart" size={15} />
        Số liệu được cập nhật theo kết quả tổng hợp. Nhấn Làm mới để tải dữ liệu
        mới nhất.
      </p>
    </main>
  );
}
