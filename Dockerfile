# Imagen multi-etapa para ejecutar cualquiera de los modulos distribuidos en contenedor
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY common/pom.xml common/
COPY broker-eventos/pom.xml broker-eventos/
COPY plataforma-sensores/pom.xml plataforma-sensores/
COPY servicio-notificaciones/pom.xml servicio-notificaciones/
COPY simuladores-externos/pom.xml simuladores-externos/
COPY common/src common/src
COPY broker-eventos/src broker-eventos/src
COPY plataforma-sensores/src plataforma-sensores/src
COPY servicio-notificaciones/src servicio-notificaciones/src
COPY simuladores-externos/src simuladores-externos/src
RUN mvn -q package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /app/broker-eventos/target /app/broker-eventos/target
COPY --from=build /app/plataforma-sensores/target /app/plataforma-sensores/target
COPY --from=build /app/servicio-notificaciones/target /app/servicio-notificaciones/target
COPY --from=build /app/simuladores-externos/target /app/simuladores-externos/target
EXPOSE 5000 6000 8443 2525 9443
CMD ["java", "-version"]
