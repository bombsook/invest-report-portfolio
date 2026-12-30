FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends python3 python-is-python3
COPY build/collector/ /data-collector/
WORKDIR /app
COPY build/libs/invest-report.jar /app/server.jar
ENV BIND_ADDRESS=0.0.0.0
USER 10001
ENTRYPOINT ["java","-jar","/app/server.jar"]
