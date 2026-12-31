# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-17 AS connectors
WORKDIR /build
COPY docker/spark/connectors-pom.xml pom.xml
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp \
    org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies \
    -DoutputDirectory=/connectors \
    -DincludeArtifactIds=spark-sql-kafka-0-10_2.12,spark-token-provider-kafka-0-10_2.12,kafka-clients,commons-pool2,mysql-connector-j,protobuf-java

FROM apache/spark:3.5.6-scala2.12-java17-python3-ubuntu
USER root
# pyspark.ml (ALS, RankingEvaluator, LSH) cần numpy; image gốc không có sẵn.
RUN python3 -m pip install --no-cache-dir numpy==1.26.4
COPY --from=connectors /connectors/ /opt/spark/jars/
WORKDIR /opt/ecommerce
COPY --chown=spark:spark Ubuntu/ ./Ubuntu/
COPY --chown=spark:spark run_analytics.sh ./run_analytics.sh
RUN sed -i 's/\r$//' run_analytics.sh && chmod +x run_analytics.sh
USER spark
ENTRYPOINT ["/opt/ecommerce/run_analytics.sh"]

