# Multi-Stage-Build: baut BrainDesk ohne lokal installiertes Java/Maven.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline || true
COPY src ./src
RUN mvn -B package -DskipTests

# Mehrsprachiges Embedding-Modell für die semantische Suche (läuft lokal, keine Daten verlassen den Server)
FROM alpine:3.20 AS model
ARG E5_BASE=https://huggingface.co/Xenova/multilingual-e5-small/resolve/main
RUN apk add --no-cache curl     && mkdir -p /models/multilingual-e5-small && cd /models/multilingual-e5-small     && curl -sSfL -o model.onnx "$E5_BASE/onnx/model_quantized.onnx"     && curl -sSfL -o tokenizer.json "$E5_BASE/tokenizer.json"     && echo "f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193  model.onnx" | sha256sum -c -     && echo "0b44a9d7b51c3c62626640cda0e2c2f70fdacdc25bbbd68038369d14ebdf4c39  tokenizer.json" | sha256sum -c -

FROM registry.access.redhat.com/ubi9/openjdk-21-runtime:1.21
ENV LANGUAGE='de_AT:de'
COPY --from=build --chown=185 /build/target/quarkus-app/lib/ /deployments/lib/
COPY --from=build --chown=185 /build/target/quarkus-app/*.jar /deployments/
COPY --from=build --chown=185 /build/target/quarkus-app/app/ /deployments/app/
COPY --from=build --chown=185 /build/target/quarkus-app/quarkus/ /deployments/quarkus/
COPY --from=model --chown=185 /models/ /deployments/models/
ENV BRAINDESK_EMBEDDINGS_MODEL_DIR=/deployments/models/multilingual-e5-small
EXPOSE 8080
USER 185
ENV JAVA_OPTS_APPEND="-Dquarkus.http.host=0.0.0.0 -Djava.util.logging.manager=org.jboss.logmanager.LogManager"
ENV JAVA_APP_JAR="/deployments/quarkus-run.jar"
ENTRYPOINT [ "/opt/jboss/container/java/run/run-java.sh" ]
