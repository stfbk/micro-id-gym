# The MIG vulnerable Keycloak (7.0.0-SNAPSHOT) of the 2019 user study, unchanged.
# Differences from MIG's own Dockerfile: eclipse-temurin:8-jre instead of the withdrawn openjdk:8-jre image, and
# the realm export extended with the test Client (see make_realm_mig.py).
FROM eclipse-temurin:8-jre
ARG keycloakvuln=0
ARG port=9100
ENV KEYCLOAKVULN=$keycloakvuln
ENV PORT=$port
WORKDIR /opt/vulnKeycloak
COPY --from=vulnkeycloak / /opt/vulnKeycloak
COPY realm-demo.json /opt/vulnKeycloak/realm-demo.json
CMD ./bin/standalone.sh -Dkeycloak.migration.action=import -Dkeycloak.migration.provider=singleFile \
    -Dkeycloak.migration.file=/opt/vulnKeycloak/realm-demo.json -Dkeycloak.migration.strategy=OVERWRITE_EXISTING \
    -Djboss.http.port=$PORT -b 0.0.0.0
