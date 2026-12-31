#!/usr/bin/env bash
set -euo pipefail

case "${1:-}" in
  namenode)
    mkdir -p /data/name
    if [ ! -f /data/name/current/VERSION ]; then
      hdfs namenode -format -nonInteractive -clusterid ecommerce-docker
    fi
    exec hdfs namenode
    ;;
  datanode)
    mkdir -p /data/data
    exec hdfs datanode
    ;;
  *)
    echo "Usage: $0 {namenode|datanode}" >&2
    exit 2
    ;;
esac

