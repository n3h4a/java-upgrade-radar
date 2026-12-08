FROM openjdk:8-jre-alpine
COPY orders-api/target/orders-api.jar /app.jar
ENV JAVA_OPTS="-Xmx512m -XX:+UseConcMarkSweepGC -XX:+PrintGCDetails"
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app.jar"]
