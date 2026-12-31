#!/usr/bin/env bash
set -euo pipefail

hdfs dfs -mkdir -p /bigdata/ecommerce/events /bigdata/ecommerce/checkpoints/events \
  /bigdata/ecommerce/dataset/raw /bigdata/ecommerce/analytics
hdfs dfs -chown -R spark:supergroup /bigdata/ecommerce
echo "HDFS directories are ready for Spark."

