#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

submit() {
  local script_name="$1"
  shift
  "${SPARK_HOME:-/opt/spark}/bin/spark-submit" \
    --master "${SPARK_MASTER:-local[2]}" \
    --driver-memory "${SPARK_DRIVER_MEMORY:-768m}" \
    --conf spark.sql.shuffle.partitions=4 \
    --conf spark.ui.enabled=false \
    "Ubuntu/$script_name" "$@"
}

case "${1:-realtime}" in
  stream)
    exec "${SPARK_HOME:-/opt/spark}/bin/spark-submit" \
      --master "${SPARK_MASTER:-local[2]}" \
      --driver-memory "${SPARK_DRIVER_MEMORY:-768m}" \
      --conf spark.sql.shuffle.partitions=4 \
      --conf spark.ui.enabled=false Ubuntu/kafka_to_hdfs.py
    ;;
  realtime)
    submit analytics_streaming_to_mysql.py --available-now
    ;;
  analytics-stream|loop)
    exec "${SPARK_HOME:-/opt/spark}/bin/spark-submit" \
      --master "${SPARK_MASTER:-local[2]}" \
      --driver-memory "${SPARK_DRIVER_MEMORY:-768m}" \
      --conf spark.sql.shuffle.partitions=4 \
      --conf spark.ui.enabled=false Ubuntu/analytics_streaming_to_mysql.py
    ;;
  dataset)
    submit dataset_etl.py
    submit dataset_analysis.py
    submit dataset_analytics_to_mysql.py
    ;;
  recommend)
    submit recommend_shop.py
    ;;
  recommend-loop)
    # Mỗi lần chạy là một spark-submit mới: chạy xong JVM thoát và trả lại RAM.
    while true; do
      submit recommend_shop.py || echo "recommend_shop failed; retry next cycle" >&2
      sleep "$(( ${RECOMMEND_INTERVAL_MINUTES:-30} * 60 ))"
    done
    ;;
  recommend-dataset)
    submit recommend_dataset.py
    ;;
  recommend-scale)
    # Đo thời gian từng bước khi số user tăng dần (mỗi mức một dòng SCALE).
    for users in ${ALS_SCALE_STEPS:-10000 50000 100000}; do
      ALS_DATASET_MAX_USERS="$users" submit recommend_dataset.py --scale-run
    done
    ;;
  *)
    echo "Usage: $0 {stream|analytics-stream|realtime|dataset|loop|recommend|recommend-loop|recommend-dataset|recommend-scale}" >&2
    exit 2
    ;;
esac

