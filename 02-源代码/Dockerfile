# 多阶段构建：构建用 JDK，运行只留 JRE，镜像更小、攻击面更少
#
# 注意：compose 里的 context 是 02-源代码，所以 COPY 路径**不带** 02-源代码/ 前缀。
# 之前写成 COPY 02-源代码/campus-bang/pom.xml，在本机没构建过，实际会直接报路径不存在。
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY campus-bang/pom.xml .
RUN mvn -B -q dependency:go-offline
COPY campus-bang/src ./src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre
# temurin 的 JRE 镜像基于 Ubuntu，默认没有 wget/curl；健康检查用 curl。
# 时区必须显式设置：容器默认 UTC，LocalDateTime.now() 会比东八区少 8 小时，
# 截止时间、「今天」计数、DDL 倒计时全部会算错（实测倒计时差 8 小时）。
ENV TZ=Asia/Shanghai
RUN apt-get update && apt-get install -y --no-install-recommends curl tzdata \
    && ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone \
    && rm -rf /var/lib/apt/lists/* \
    && useradd -r -u 1001 -m campus
WORKDIR /app
COPY --from=build /src/target/campus-bang.jar app.jar
RUN mkdir -p /app/upload && chown -R campus:campus /app
USER campus
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai"
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
  CMD ["/bin/sh","-c","curl -fsS http://127.0.0.1:8080/api/health | grep -q '\"status\":\"up\"'"]
ENTRYPOINT ["sh","-c","exec java $JAVA_OPTS -jar /app/app.jar"]
